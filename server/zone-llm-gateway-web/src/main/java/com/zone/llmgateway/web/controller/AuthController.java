package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.request.LoginCmd;
import com.zone.llmgateway.service.request.LoginReq;
import com.zone.llmgateway.service.response.AdminMeRes;
import com.zone.llmgateway.service.response.LogoutRes;
import com.zone.llmgateway.service.response.LoginRes;
import com.zone.llmgateway.service.service.AdminAuthAppService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.common.util.ZoneIpUtils;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import com.zone.middleware.security.context.ZoneSecurityContext;
import com.zone.middleware.security.web.ZoneAuthTokenResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 管理面认证接入（spec admin-api R1）；/auth/me 为 GET 白名单。
 */
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck   // 管理面签名鉴权链；login 为唯一免登录态端点（类级只验签名）
@RequiredArgsConstructor
public class AuthController {

    private final AdminAuthAppService authAppService;

    private static String clientIp(HttpServletRequest request) {
        return ZoneIpUtils.getClientIp(request);
    }

    @PostMapping("/auth/login")
    public ZoneResult<LoginRes> login(@Valid @RequestBody LoginReq req, HttpServletRequest request) {
        return ZoneResult.ok(authAppService.login(new LoginCmd(req.getUsername(), req.getPassword(), clientIp(request))));
    }

    /**
     * 登出：吊销当前会话令牌（签名 + 登录态校验后可达）。
     */
    @ZoneSignCheck(requireLogin = true)
    @PostMapping("/auth/logout")
    public ZoneResult<LogoutRes> logout(HttpServletRequest request) {
        String token = ZoneAuthTokenResolver.resolve(request);
        return ZoneResult.ok(authAppService.logout(token));
    }

    /**
     * GET 白名单：当前会话信息（签名 + 登录态校验；登录态经 ZoneSecurityContext 门面读取）。
     */
    @ZoneSignCheck(requireLogin = true)
    @GetMapping("/auth/me")
    public ZoneResult<AdminMeRes> me() {
        return ZoneResult.ok(authAppService.currentSession(ZoneSecurityContext.currentUser(AdminSession.class)));
    }
}

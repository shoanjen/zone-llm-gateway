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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 管理面认证接入（spec admin-api R1）；/auth/me 为 GET 白名单。
 */
@Tag(name = "认证", description = "管理员登录/登出/会话自省（spec admin-api R1）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck   // 管理面签名鉴权链；login 为唯一免登录态端点（类级只验签名）
@RequiredArgsConstructor
public class AuthController {

    private final AdminAuthAppService authAppService;
    private final com.zone.llmgateway.service.service.ActorQueryService actorQueryService;

    private static String clientIp(HttpServletRequest request) {
        return ZoneIpUtils.getClientIp(request);
    }

    /**
     * 登录：验证凭据并签发可吊销会话（免登录态，仅验签名；连续失败触发 IP 锁）。
     */
    @Operation(summary = "登录：验证凭据并签发可吊销会话（免登录态，仅验签名）")
    @PostMapping("/auth/login")
    public ZoneResult<LoginRes> login(@Valid @RequestBody LoginReq req, HttpServletRequest request) {
        return ZoneResult.ok(authAppService.login(new LoginCmd(req.getUsername(), req.getPassword(), clientIp(request))));
    }

    /**
     * 登出：吊销当前会话令牌（签名 + 登录态校验后可达）。
     */
    @Operation(summary = "登出：吊销当前会话令牌")
    @ZoneSignCheck(requireLogin = true)
    @PostMapping("/auth/logout")
    public ZoneResult<LogoutRes> logout(HttpServletRequest request) {
        String token = ZoneAuthTokenResolver.resolve(request);
        return ZoneResult.ok(authAppService.logout(token));
    }

    /**
     * 会话自省：当前管理员信息（GET 白名单；签名 + 登录态校验，登录态经 ZoneSecurityContext 门面读取）。
     */
    @Operation(summary = "会话自省：当前管理员信息（GET 白名单）")
    @ZoneSignCheck(requireLogin = true)
    @GetMapping("/auth/me")
    public ZoneResult<AdminMeRes> me() {
        return ZoneResult.ok(actorQueryService.meProfile(ZoneSecurityContext.currentUser(AdminSession.class)));
    }
}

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
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck   // 管理面签名鉴权链；login 为唯一免登录态端点（类级只验签名）
@RequiredArgsConstructor
public class AuthController {

    private final AdminAuthAppService authAppService;
    private final com.zone.llmgateway.domain.gateway.AuditSink auditSink;
    private final com.zone.llmgateway.service.service.ActorQueryService actorQueryService;
    private final com.zone.llmgateway.service.service.IdentitySourceAdminService identitySourceAdminService;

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
     * 已启用身份源清单（免登录态；登录页渲染外部登录按钮，含后端拼装的授权页 URL）。
     */
    @Operation(summary = "已启用身份源清单（免登录态）")
    @GetMapping("/auth/identity-sources")
    public ZoneResult<java.util.List<com.zone.llmgateway.service.response.PublicSourceRes>> identitySources() {
        return ZoneResult.ok(identitySourceAdminService.enabledSources());
    }

    /**
     * 外部身份登录（免登录态，仅验签名）：授权码换身份 → 账号合并三链（命中/唯一绑定/零命中建档/多命中拒绝）。
     */
    @Operation(summary = "外部身份登录：授权码换身份（免登录态，仅验签名）")
    @PostMapping("/auth/oauth/login")
    public ZoneResult<LoginRes> oauthLogin(@Valid @RequestBody com.zone.llmgateway.service.request.OAuthLoginReq req,
                                           HttpServletRequest request) {
        return ZoneResult.ok(authAppService.oauthLogin(new com.zone.llmgateway.service.request.OAuthLoginCmd(
                req.getSource(), req.getCode(), req.getRedirectUri(), clientIp(request))));
    }

    /**
     * 登出：吊销当前会话令牌（签名 + 登录态校验后可达）。
     */
    @Operation(summary = "登出：吊销当前会话令牌")
    @ZoneSignCheck(requireLogin = true)
    @PostMapping("/auth/logout")
    public ZoneResult<LogoutRes> logout(HttpServletRequest request) {
        String token = ZoneAuthTokenResolver.resolve(request);
        LogoutRes res = ZoneResult.ok(authAppService.logout(token)).getData();
        // 批 4 US4：主动登出事件（与强制重置 session_revoked/单端互斥 kicksOldSession 可区分）
        try {
            AdminSession session = com.zone.middleware.security.context.ZoneSecurityContext.currentUser(AdminSession.class);
            String username = session == null ? "unknown" : session.username();
            Long memberId = session == null ? null : safeParse(session.userId());
            auditSink.record(new com.zone.llmgateway.domain.valueobject.AuditEntry(
                    memberId, username, com.zone.llmgateway.domain.valueobject.AuditEntry.KIND_MEMBER,
                    "logout", "auth", "auth:" + username,
                    "{\"username\":\"" + username + "\",\"kind\":\"explicit_logout\"}",
                    com.zone.llmgateway.domain.valueobject.AuditEntry.RESULT_OK, null,
                    com.zone.middleware.common.util.ZoneIpUtils.getClientIp(request),
                    com.zone.middleware.log.ZoneTraceContext.getTraceId(),
                    com.zone.middleware.log.ZoneTraceContext.getReqId()));
        } catch (RuntimeException ignored) {
            // fail-open：审计不阻断登出
        }
        return ZoneResult.ok(res);
    }

    private static Long safeParse(String v) {
        try {
            return Long.valueOf(v);
        } catch (NumberFormatException e) {
            return null;
        }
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

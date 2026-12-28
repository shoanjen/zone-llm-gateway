package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.web.audit.Audited;
import com.zone.llmgateway.service.request.SetupAdminReq;
import com.zone.llmgateway.service.request.SetupIdentitySourceReq;
import com.zone.llmgateway.service.response.IdentitySourceRes;
import com.zone.llmgateway.service.response.LoginRes;
import com.zone.llmgateway.service.response.SetupStatusRes;
import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.service.SetupAppService;
import com.zone.middleware.security.token.ZoneTokenService;
import com.zone.middleware.security.web.ZoneAuthTokenResolver;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 初始化向导接入（US4，spec 003 contracts §1）：类级仅签名免登录态（同 /auth/login 模式）；
 * 全部写端点服务端零成员守卫 BIZ-7007——初始化窗口在第一名成员产生后自动关闭（research D11）。
 */
@Tag(name = "初始化向导", description = "首次安装向导：建超管 →（可选）配身份源（零成员窗口）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck
@RequiredArgsConstructor
public class SetupController {

    private final SetupAppService setupAppService;
    private final ZoneTokenService tokenService;

    /**
     * 初始化状态：前端首屏判定是否进向导。
     */
    @Operation(summary = "初始化状态（零成员=未初始化）")
    @GetMapping("/setup/status")
    public ZoneResult<SetupStatusRes> status() {
        return ZoneResult.ok(setupAppService.status());
    }

    /**
     * 创建第一个超级管理员：成功即登录（token 一次性返回）。
     */
    @Operation(summary = "向导建超管（成功即登录）")
    @PostMapping("/setup/admin")
    @Audited(action = "setup_admin", resourceType = "member")
    public ZoneResult<LoginRes> admin(@Valid @RequestBody SetupAdminReq req) {
        return ZoneResult.ok(setupAppService.admin(req));
    }

    /**
     * 配置并启用外部身份源（可选步骤；测试失败可 skipTest 跳过）。
     */
    @Operation(summary = "向导配身份源（可选）")
    @PostMapping("/setup/identity-source")
    @Audited(action = "setup_identity_source", resourceType = "identity_source")
    public ZoneResult<IdentitySourceRes> identitySource(@Valid @RequestBody SetupIdentitySourceReq req,
                                                        jakarta.servlet.http.HttpServletRequest request) {
        // 第二步窗口：第一步返回的 token 天然携带（平台管理员）——web 侧解析（落位表：parse 侧归 web）
        String token = ZoneAuthTokenResolver.resolve(request);
        AdminSession operator = token == null ? null : tokenService.parseToken(token, AdminSession.class);
        return ZoneResult.ok(setupAppService.identitySource(req, operator));
    }
}

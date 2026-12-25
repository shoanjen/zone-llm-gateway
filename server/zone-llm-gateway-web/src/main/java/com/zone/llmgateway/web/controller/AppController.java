package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.*;
import com.zone.llmgateway.service.response.ApiKeyRes;
import com.zone.llmgateway.service.response.AppRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.KeyIssuedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.AppAdminService;
import com.zone.llmgateway.web.audit.Audited;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 应用与密钥管理接入（FR-04 / spec admin-api R2；动作式 POST）。
 */
@Tag(name = "应用与密钥", description = "应用 CRUD/默认路由绑定/密钥全生命周期（FR-04 / spec admin-api R2）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN})
@RequiredArgsConstructor
public class AppController {

    private final AppAdminService appAdminService;

    /** 应用分页：按关键字/状态检索应用列表。 */
    @Operation(summary = "应用分页：按关键字/状态检索应用列表")
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.READ_ONLY})
    @PostMapping("/apps/page")
    public ZoneResult<PageRes<AppRes>> page(@Valid @RequestBody AppPageReq req) {
        var result = appAdminService.page(req);
        return ZoneResult.ok(result);
    }

    /** 创建应用：登记限流/配额基线，可同时绑定默认路由。 */
    @Operation(summary = "创建应用：登记限流/配额基线，可绑定默认路由")
    @PostMapping("/apps/create")
    @Audited(action = "create_app", resourceType = "app")
    public ZoneResult<AppRes> create(@Valid @RequestBody AppUpsertReq req) {
        return ZoneResult.ok(appAdminService.create(req));
    }

    /** 更新应用：修改名称/限流/配额等基线信息。 */
    @Operation(summary = "更新应用：修改名称/限流/配额等基线信息")
    @PostMapping("/apps/update")
    @Audited(action = "update_app", resourceType = "app")
    public ZoneResult<AppRes> update(@Valid @RequestBody AppUpsertReq req) {
        return ZoneResult.ok(appAdminService.update(req));
    }

    /** 删除应用：连同密钥解除引用。 */
    @Operation(summary = "删除应用：连同密钥解除引用")
    @PostMapping("/apps/delete")
    @Audited(action = "delete_app", resourceType = "app")
    public ZoneResult<DeletedRes> delete(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(appAdminService.delete(req));
    }

    /** 设置应用默认路由：密钥未绑定路由时按三层解析回落（APP 级）。 */
    @Operation(summary = "设置应用默认路由：密钥未绑定时三层解析回落（APP 级）")
    @PostMapping("/apps/default-route")
    @Audited(action = "set_app_default_route", resourceType = "app")
    public ZoneResult<AppRes> setDefaultRoute(@Valid @RequestBody AppDefaultRouteReq req) {
        return ZoneResult.ok(appAdminService.setDefaultRoute(req));
    }

    /** 设置项目审批门槛（批 3b US3）：即时生效，在途申请不受影响；null=保持现值。 */
    @Operation(summary = "设置审批门槛：签发/提额需审批（批 3b，即时生效）")
    @PostMapping("/apps/approval-policy")
    @Audited(action = "approval_policy", resourceType = "app")
    public ZoneResult<com.zone.llmgateway.service.response.AppApprovalPolicyRes> setApprovalPolicy(
            @Valid @RequestBody AppApprovalPolicyReq req) {
        return ZoneResult.ok(appAdminService.setApprovalPolicy(req));
    }

    /** 密钥分页：按应用检索密钥列表（含掩码展示与归属人）。 */
    @Operation(summary = "密钥分页：按应用检索密钥列表（掩码展示）")
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.READ_ONLY})
    @PostMapping("/apps/keys/page")
    public ZoneResult<PageRes<ApiKeyRes>> keys(@Valid @RequestBody KeyPageReq req) {
        var result = appAdminService.keys(req);
        return ZoneResult.ok(result);
    }

    /** 签发密钥：明文一次性返回并直写凭据文件（此后仅见掩码）。 */
    @Operation(summary = "签发密钥：明文一次性返回并直写凭据文件")
    @PostMapping("/apps/keys/issue")
    @Audited(action = "issue_key", resourceType = "api_key")
    public ZoneResult<com.zone.llmgateway.service.response.IssueOutcomeRes> issueKey(@Valid @RequestBody KeyIssueReq req) {
        return ZoneResult.ok(appAdminService.issueKey(req));
    }

    /** 保存密钥公平使用限额（批 3a US4；null=清除该限额）。 */
    @Operation(summary = "保存密钥限额：QPM/并发/日 token（批 3a）")
    @PostMapping("/keys/limit")
    @Audited(action = "update_key_limit", resourceType = "api_key")
    public ZoneResult<ApiKeyRes> setKeyLimit(@Valid @RequestBody KeyLimitReq req) {
        return ZoneResult.ok(appAdminService.setKeyLimit(req));
    }

    /** 启停密钥：停用后数据面调用即 401（防枚举统一归 invalid_api_key）。 */
    @Operation(summary = "启停密钥：停用后数据面调用即 401")
    @PostMapping("/keys/status")
    @Audited(action = "update_key_status", resourceType = "api_key")
    public ZoneResult<ApiKeyRes> setKeyStatus(@Valid @RequestBody KeyStatusReq req) {
        return ZoneResult.ok(appAdminService.setKeyStatus(req));
    }

    /** 补录密钥归属人：仅对未归属（owner 为空）密钥生效。 */
    @Operation(summary = "补录密钥归属人：仅对未归属密钥生效")
    @PostMapping("/keys/owner")
    @Audited(action = "set_key_owner", resourceType = "api_key")
    public ZoneResult<ApiKeyRes> setKeyOwner(@Valid @RequestBody KeyOwnerReq req) {
        return ZoneResult.ok(appAdminService.setKeyOwner(req));
    }

    /** 设置密钥级路由覆盖：三层路由解析中优先级最高（KEY 级）。 */
    @Operation(summary = "设置密钥级路由覆盖：三层解析优先级最高（KEY 级）")
    @PostMapping("/keys/route")
    @Audited(action = "set_key_route", resourceType = "api_key")
    public ZoneResult<ApiKeyRes> setKeyRoute(@Valid @RequestBody KeyRouteReq req) {
        return ZoneResult.ok(appAdminService.setKeyRoute(req));
    }

    /** 删除密钥：立即失效并清理凭据缓存。 */
    @Operation(summary = "删除密钥：立即失效并清理凭据缓存")
    @PostMapping("/keys/delete")
    @Audited(action = "delete_key", resourceType = "api_key")
    public ZoneResult<DeletedRes> deleteKey(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(appAdminService.deleteKey(req));
    }
}

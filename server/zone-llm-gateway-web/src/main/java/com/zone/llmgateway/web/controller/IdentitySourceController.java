package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.web.audit.Audited;
import com.zone.llmgateway.service.request.IdentitySourceSaveReq;
import com.zone.llmgateway.service.request.IdentitySourceStatusReq;
import com.zone.llmgateway.service.response.IdentitySourceRes;
import com.zone.llmgateway.service.response.IdentitySourceTestRes;
import com.zone.llmgateway.service.service.IdentitySourceAdminService;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 身份源配置接入（US4；US6 增补 sync/sync-runs）：平台管理员专属（矩阵 contracts/frontend.md）。
 */
@Tag(name = "身份源", description = "飞书/企微/钉钉身份源配置、启停、连通性探测（spec 003 contracts §5）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck
@RequiredArgsConstructor
public class IdentitySourceController {

    private final IdentitySourceAdminService identitySourceAdminService;
    private final com.zone.llmgateway.service.service.DirectorySyncService directorySyncService;

    /**
     * 全部身份源配置（凭据只出掩码）。
     */
    @Operation(summary = "身份源配置列表")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/identity-sources/page")
    public ZoneResult<List<IdentitySourceRes>> page() {
        return ZoneResult.ok(identitySourceAdminService.page());
    }

    /**
     * 保存身份源（upsert；credential 传空保持现值）。
     */
    @Operation(summary = "保存身份源（upsert）")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/identity-sources/save")
    @Audited(action = "save_identity_source", resourceType = "identity_source")
    public ZoneResult<IdentitySourceRes> save(@Valid @RequestBody IdentitySourceSaveReq req) {
        return ZoneResult.ok(identitySourceAdminService.save(req));
    }

    /**
     * 启停身份源（即时生效）。
     */
    @Operation(summary = "启停身份源")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/identity-sources/status")
    @Audited(action = "update_identity_source_status", resourceType = "identity_source")
    public ZoneResult<IdentitySourceRes> status(@Valid @RequestBody IdentitySourceStatusReq req) {
        return ZoneResult.ok(identitySourceAdminService.status(req));
    }

    /**
     * 手动触发全量同步（FR-030），完成返回报告。
     */
    @Operation(summary = "手动同步")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/identity-sources/sync")
    @Audited(action = "sync_identity_source", resourceType = "identity_source")
    public ZoneResult<com.zone.llmgateway.service.response.SyncRunRes> sync(
            @org.springframework.web.bind.annotation.RequestBody @jakarta.validation.Valid com.zone.llmgateway.service.request.IdentitySourceTestReq req) {
        return ZoneResult.ok(directorySyncService.sync(req.getType(), true));
    }

    /**
     * 同步历史分页（自动同步的报告入口）。
     */
    @Operation(summary = "同步历史分页")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/identity-sources/sync-runs/page")
    public ZoneResult<com.zone.llmgateway.service.response.PageRes<com.zone.llmgateway.service.response.SyncRunRes>> syncRuns(
            @org.springframework.web.bind.annotation.RequestBody @jakarta.validation.Valid com.zone.llmgateway.service.request.SyncRunsPageReq req) {
        return ZoneResult.ok(directorySyncService.syncRunsPage(req.getSourceType(), req.getPage(), req.getSize()));
    }

    /**
     * 连通性/凭据探测。
     */
    @Operation(summary = "测试连接")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/identity-sources/test")
    public ZoneResult<IdentitySourceTestRes> test(@Valid @RequestBody com.zone.llmgateway.service.request.IdentitySourceTestReq req) {
        return ZoneResult.ok(identitySourceAdminService.test(req.getType()));
    }
}

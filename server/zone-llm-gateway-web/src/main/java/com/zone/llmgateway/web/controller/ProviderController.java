package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.ProviderPageReq;
import com.zone.llmgateway.service.request.ProviderReq;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.ProviderRes;
import com.zone.llmgateway.service.service.ProviderAdminService;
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
 * 上游厂商管理接入（spec provider-management；动作式 POST）。响应实体不含 apiKey，密钥永不回显。
 */
@Tag(name = "厂商管理", description = "上游厂商主数据 CRUD；API Key 保存后直写凭据文件，永不回显（spec provider-management）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.READ_ONLY})
@RequiredArgsConstructor
public class ProviderController {

    private final ProviderAdminService providerAdminService;

    /** 厂商分页：检索上游厂商主数据（加载失败前端退化内置清单）。 */
    @Operation(summary = "厂商分页：检索上游厂商主数据")
    @PostMapping("/providers/page")
    public ZoneResult<PageRes<ProviderRes>> page(@Valid @RequestBody ProviderPageReq req) {
        var result = providerAdminService.page(req);
        return ZoneResult.ok(result);
    }

    /** 创建厂商：登记名称/适配器/API Key（明文直写凭据文件，免重启换 key）。 */
    @Operation(summary = "创建厂商：登记名称/适配器/API Key（直写凭据文件）")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/providers/create")
    @Audited(action = "create_provider", resourceType = "provider")
    public ZoneResult<ProviderRes> create(@Valid @RequestBody ProviderReq req) {
        return ZoneResult.ok(providerAdminService.create(req));
    }

    /** 更新厂商：修改名称/适配器/换绑 API Key（响应不含 apiKey）。 */
    @Operation(summary = "更新厂商：修改名称/适配器/换绑 API Key（不回显）")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/providers/update")
    @Audited(action = "update_provider", resourceType = "provider")
    public ZoneResult<ProviderRes> update(@Valid @RequestBody ProviderReq req) {
        return ZoneResult.ok(providerAdminService.update(req));
    }

    /** 删除厂商：被渠道引用时不可删（先解除引用）。 */
    @Operation(summary = "删除厂商：被渠道引用时不可删")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/providers/delete")
    @Audited(action = "delete_provider", resourceType = "provider")
    public ZoneResult<DeletedRes> delete(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(providerAdminService.delete(req));
    }
}


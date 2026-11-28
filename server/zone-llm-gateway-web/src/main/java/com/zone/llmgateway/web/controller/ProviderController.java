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
import com.zone.middleware.security.annotation.ZoneSignCheck;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 上游厂商管理接入（spec provider-management；动作式 POST）。响应实体不含 apiKey，密钥永不回显。
 */
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequiredArgsConstructor
public class ProviderController {

    private final ProviderAdminService providerAdminService;

    @PostMapping("/providers/page")
    public ZoneResult<PageRes<ProviderRes>> page(@Valid @RequestBody ProviderPageReq req) {
        var result = providerAdminService.page(req);
        return ZoneResult.ok(result);
    }

    @PostMapping("/providers/create")
    @Audited(action = "create_provider", resourceType = "provider")
    public ZoneResult<ProviderRes> create(@Valid @RequestBody ProviderReq req) {
        return ZoneResult.ok(providerAdminService.create(req));
    }

    @PostMapping("/providers/update")
    @Audited(action = "update_provider", resourceType = "provider")
    public ZoneResult<ProviderRes> update(@Valid @RequestBody ProviderReq req) {
        return ZoneResult.ok(providerAdminService.update(req));
    }

    @PostMapping("/providers/delete")
    @Audited(action = "delete_provider", resourceType = "provider")
    public ZoneResult<DeletedRes> delete(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(providerAdminService.delete(req));
    }
}

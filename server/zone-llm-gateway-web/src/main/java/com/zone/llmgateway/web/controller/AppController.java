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
import com.zone.middleware.security.annotation.ZoneSignCheck;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 应用与密钥管理接入（FR-04 / spec admin-api R2；动作式 POST）。
 */
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequiredArgsConstructor
public class AppController {

    private final AppAdminService appAdminService;

    @PostMapping("/apps/page")
    public ZoneResult<PageRes<AppRes>> page(@Valid @RequestBody AppPageReq req) {
        var result = appAdminService.page(req);
        return ZoneResult.ok(result);
    }

    @PostMapping("/apps/create")
    @Audited(action = "create_app", resourceType = "app")
    public ZoneResult<AppRes> create(@Valid @RequestBody AppUpsertReq req) {
        return ZoneResult.ok(appAdminService.create(req));
    }

    @PostMapping("/apps/update")
    @Audited(action = "update_app", resourceType = "app")
    public ZoneResult<AppRes> update(@Valid @RequestBody AppUpsertReq req) {
        return ZoneResult.ok(appAdminService.update(req));
    }

    @PostMapping("/apps/delete")
    @Audited(action = "delete_app", resourceType = "app")
    public ZoneResult<DeletedRes> delete(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(appAdminService.delete(req));
    }

    @PostMapping("/apps/default-route")
    @Audited(action = "set_app_default_route", resourceType = "app")
    public ZoneResult<AppRes> setDefaultRoute(@Valid @RequestBody AppDefaultRouteReq req) {
        return ZoneResult.ok(appAdminService.setDefaultRoute(req));
    }

    @PostMapping("/apps/keys/page")
    public ZoneResult<PageRes<ApiKeyRes>> keys(@Valid @RequestBody KeyPageReq req) {
        var result = appAdminService.keys(req);
        return ZoneResult.ok(result);
    }

    @PostMapping("/apps/keys/issue")
    @Audited(action = "issue_key", resourceType = "api_key")
    public ZoneResult<KeyIssuedRes> issueKey(@Valid @RequestBody KeyIssueReq req) {
        return ZoneResult.ok(appAdminService.issueKey(req));
    }

    @PostMapping("/keys/status")
    @Audited(action = "update_key_status", resourceType = "api_key")
    public ZoneResult<ApiKeyRes> setKeyStatus(@Valid @RequestBody KeyStatusReq req) {
        return ZoneResult.ok(appAdminService.setKeyStatus(req));
    }

    @PostMapping("/keys/owner")
    @Audited(action = "set_key_owner", resourceType = "api_key")
    public ZoneResult<ApiKeyRes> setKeyOwner(@Valid @RequestBody KeyOwnerReq req) {
        return ZoneResult.ok(appAdminService.setKeyOwner(req));
    }

    @PostMapping("/keys/route")
    @Audited(action = "set_key_route", resourceType = "api_key")
    public ZoneResult<ApiKeyRes> setKeyRoute(@Valid @RequestBody KeyRouteReq req) {
        return ZoneResult.ok(appAdminService.setKeyRoute(req));
    }

    @PostMapping("/keys/delete")
    @Audited(action = "delete_key", resourceType = "api_key")
    public ZoneResult<DeletedRes> deleteKey(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(appAdminService.deleteKey(req));
    }
}

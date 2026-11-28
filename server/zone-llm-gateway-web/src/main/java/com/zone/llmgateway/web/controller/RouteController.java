package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.RoutePageReq;
import com.zone.llmgateway.service.request.RouteTargetsReq;
import com.zone.llmgateway.service.request.RouteUpsertReq;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.RouteRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.RouteTargetRes;
import com.zone.llmgateway.service.service.RouteAdminService;
import com.zone.llmgateway.web.audit.Audited;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 路由管理接入（FR-07 / spec admin-api R4；协议：admin-api-protocol 动作式 POST）。
 */
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequiredArgsConstructor
public class RouteController {

    private final RouteAdminService routeAdminService;

    @PostMapping("/routes/page")
    public ZoneResult<PageRes<RouteRes>> page(@Valid @RequestBody RoutePageReq req) {
        var result = routeAdminService.page(req);
        return ZoneResult.ok(result);
    }

    @PostMapping("/routes/create")
    @Audited(action = "create_route", resourceType = "route")
    public ZoneResult<RouteRes> create(@Valid @RequestBody RouteUpsertReq req) {
        return ZoneResult.ok(routeAdminService.create(req));
    }

    @PostMapping("/routes/update")
    @Audited(action = "update_route", resourceType = "route")
    public ZoneResult<RouteRes> update(@Valid @RequestBody RouteUpsertReq req) {
        return ZoneResult.ok(routeAdminService.update(req));
    }

    @PostMapping("/routes/targets")
    @Audited(action = "update_route_targets", resourceType = "route")
    public ZoneResult<List<RouteTargetRes>> saveTargets(@Valid @RequestBody RouteTargetsReq req) {
        return ZoneResult.ok(routeAdminService.saveTargets(req));
    }

    @PostMapping("/routes/delete")
    @Audited(action = "delete_route", resourceType = "route")
    public ZoneResult<DeletedRes> delete(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(routeAdminService.delete(req));
    }
}

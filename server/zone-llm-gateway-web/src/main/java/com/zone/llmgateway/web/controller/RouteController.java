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

import java.util.List;

/**
 * 路由管理接入（FR-07 / spec admin-api R4；协议：admin-api-protocol 动作式 POST）。
 */
@Tag(name = "路由管理", description = "路由别名 CRUD 与容灾候选链维护（FR-07 / spec admin-api R4）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.READ_ONLY})
@RequiredArgsConstructor
public class RouteController {

    private final RouteAdminService routeAdminService;

    /** 路由分页：检索对外路由别名列表。 */
    @Operation(summary = "路由分页：检索对外路由别名列表")
    @PostMapping("/routes/page")
    public ZoneResult<PageRes<RouteRes>> page(@Valid @RequestBody RoutePageReq req) {
        var result = routeAdminService.page(req);
        return ZoneResult.ok(result);
    }

    /** 创建路由：登记对外模型别名与容灾上限（保存后 5s 热生效）。 */
    @Operation(summary = "创建路由：登记对外别名与容灾上限（5s 热生效）")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/routes/create")
    @Audited(action = "create_route", resourceType = "route")
    public ZoneResult<RouteRes> create(@Valid @RequestBody RouteUpsertReq req) {
        return ZoneResult.ok(routeAdminService.create(req));
    }

    /** 更新路由：修改别名/容灾上限等基础信息（候选链另经 targets 整链提交）。 */
    @Operation(summary = "更新路由：修改别名/容灾上限等基础信息")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/routes/update")
    @Audited(action = "update_route", resourceType = "route")
    public ZoneResult<RouteRes> update(@Valid @RequestBody RouteUpsertReq req) {
        return ZoneResult.ok(routeAdminService.update(req));
    }

    /** 整链替换候选：按 priority/weight 全量覆盖容灾候选（先删后插）。 */
    @Operation(summary = "整链替换候选：按 priority/weight 全量覆盖容灾候选")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/routes/targets")
    @Audited(action = "update_route_targets", resourceType = "route")
    public ZoneResult<List<RouteTargetRes>> saveTargets(@Valid @RequestBody RouteTargetsReq req) {
        return ZoneResult.ok(routeAdminService.saveTargets(req));
    }

    /** 删除路由：解除应用默认路由与密钥绑定引用。 */
    @Operation(summary = "删除路由：解除应用默认路由与密钥绑定引用")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/routes/delete")
    @Audited(action = "delete_route", resourceType = "route")
    public ZoneResult<DeletedRes> delete(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(routeAdminService.delete(req));
    }
}


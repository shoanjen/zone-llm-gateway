package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.entity.RouteTarget;

import java.util.List;

/**
 * 路由聚合仓储（gw_route + gw_route_target，含绑定引用计数）。
 */
public interface RouteRepository {

    PageResult<Route> page(PageQuery q);

    List<RouteTarget> targetsOf(Long routeId);

    long countAppRefs(Long routeId);

    long countKeyRefs(Long routeId);

    Route requireById(Long id);

    boolean existsByAlias(String alias);

    Route save(Route route);

    Route updateById(Route patch);

    List<RouteTarget> replaceTargets(Long routeId, List<RouteTarget> targets);

    /**
     * 删除路由并清空引用（应用默认/Key 覆盖置空，route-app-binding spec R4）+ 删候选。
     */
    void deleteWithUnbind(Long routeId);
}

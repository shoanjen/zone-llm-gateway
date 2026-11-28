package com.zone.llmgateway.service.converter;

import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.entity.RouteTarget;
import com.zone.llmgateway.service.response.RouteRes;
import com.zone.llmgateway.service.response.RouteTargetRes;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Route / RouteTarget 实体 → 路由 Res。
 */
@Component
public class RouteConverter {

    public RouteRes toRes(Route r, List<RouteTargetRes> targets, Long refCount) {
        return new RouteRes(r.getId(), r.getAlias(), r.getName(), r.getMaxFailover(), r.getStatus(),
                r.getRemark(), targets, refCount);
    }

    public RouteTargetRes toTargetRes(RouteTarget t) {
        return new RouteTargetRes(t.getId(), t.getRouteId(), t.getChannelId(), t.getModelId(),
                t.getPriority(), t.getWeight(), t.getDegraded(), t.getEnabled());
    }
}

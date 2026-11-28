package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.RouteTarget;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRouteTargetDO;

/**
 * DO ↔ 领域实体转换器：GwRouteTargetDO ↔ RouteTarget（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwRouteTargetTranslator {

    private GwRouteTargetTranslator() {
    }

    public static RouteTarget toEntity(GwRouteTargetDO d) {
        if (d == null) return null;
        RouteTarget e = new RouteTarget();
        e.setId(d.getId());
        e.setRouteId(d.getRouteId());
        e.setChannelId(d.getChannelId());
        e.setModelId(d.getModelId());
        e.setPriority(d.getPriority());
        e.setWeight(d.getWeight());
        e.setDegraded(d.getDegraded());
        e.setEnabled(d.getEnabled());
        return e;
    }

    public static GwRouteTargetDO toDo(RouteTarget e) {
        if (e == null) return null;
        GwRouteTargetDO d = new GwRouteTargetDO();
        d.setId(e.getId());
        d.setRouteId(e.getRouteId());
        d.setChannelId(e.getChannelId());
        d.setModelId(e.getModelId());
        d.setPriority(e.getPriority());
        d.setWeight(e.getWeight());
        d.setDegraded(e.getDegraded());
        d.setEnabled(e.getEnabled());
        return d;
    }
}

package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRouteDO;

/**
 * DO ↔ 领域实体转换器：GwRouteDO ↔ Route（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwRouteTranslator {

    private GwRouteTranslator() {
    }

    public static Route toEntity(GwRouteDO d) {
        if (d == null) return null;
        Route e = new Route();
        e.setId(d.getId());
        e.setAlias(d.getAlias());
        e.setName(d.getName());
        e.setMaxFailover(d.getMaxFailover());
        e.setStatus(d.getStatus());
        e.setRemark(d.getRemark());
        return e;
    }

    public static GwRouteDO toDo(Route e) {
        if (e == null) return null;
        GwRouteDO d = new GwRouteDO();
        d.setId(e.getId());
        d.setAlias(e.getAlias());
        d.setName(e.getName());
        d.setMaxFailover(e.getMaxFailover());
        d.setStatus(e.getStatus());
        d.setRemark(e.getRemark());
        return d;
    }
}

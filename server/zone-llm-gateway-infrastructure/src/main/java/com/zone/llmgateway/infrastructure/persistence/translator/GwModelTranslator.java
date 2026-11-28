package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwModelDO;

/**
 * DO ↔ 领域实体转换器：GwModelDO ↔ Model（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwModelTranslator {

    private GwModelTranslator() {
    }

    public static Model toEntity(GwModelDO d) {
        if (d == null) return null;
        Model e = new Model();
        e.setId(d.getId());
        e.setChannelId(d.getChannelId());
        e.setModelName(d.getModelName());
        e.setCapability(d.getCapability());
        e.setContextLength(d.getContextLength());
        e.setPriceIn(d.getPriceIn());
        e.setPriceOut(d.getPriceOut());
        e.setStatus(d.getStatus());
        e.setRemark(d.getRemark());
        return e;
    }

    public static GwModelDO toDo(Model e) {
        if (e == null) return null;
        GwModelDO d = new GwModelDO();
        d.setId(e.getId());
        d.setChannelId(e.getChannelId());
        d.setModelName(e.getModelName());
        d.setCapability(e.getCapability());
        d.setContextLength(e.getContextLength());
        d.setPriceIn(e.getPriceIn());
        d.setPriceOut(e.getPriceOut());
        d.setStatus(e.getStatus());
        d.setRemark(e.getRemark());
        return d;
    }
}

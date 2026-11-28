package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.Provider;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwProviderDO;

/**
 * DO ↔ 领域实体转换器：GwProviderDO ↔ Provider（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwProviderTranslator {

    private GwProviderTranslator() {
    }

    public static Provider toEntity(GwProviderDO d) {
        if (d == null) return null;
        Provider e = new Provider();
        e.setId(d.getId());
        e.setCode(d.getCode());
        e.setDisplayName(d.getDisplayName());
        e.setAdapter(d.getAdapter());
        e.setBaseUrl(d.getBaseUrl());
        e.setEnvKey(d.getEnvKey());
        e.setStatus(d.getStatus());
        e.setRemark(d.getRemark());
        e.setCreatedAt(d.getCreatedAt());
        e.setUpdatedAt(d.getUpdatedAt());
        return e;
    }

    public static GwProviderDO toDo(Provider e) {
        if (e == null) return null;
        GwProviderDO d = new GwProviderDO();
        d.setId(e.getId());
        d.setCode(e.getCode());
        d.setDisplayName(e.getDisplayName());
        d.setAdapter(e.getAdapter());
        d.setBaseUrl(e.getBaseUrl());
        d.setEnvKey(e.getEnvKey());
        d.setStatus(e.getStatus());
        d.setRemark(e.getRemark());
        d.setCreatedAt(e.getCreatedAt());
        d.setUpdatedAt(e.getUpdatedAt());
        return d;
    }
}

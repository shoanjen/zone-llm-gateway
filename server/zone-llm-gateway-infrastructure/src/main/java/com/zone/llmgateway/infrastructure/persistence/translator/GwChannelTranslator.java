package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.Channel;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwChannelDO;

/**
 * DO ↔ 领域实体转换器：GwChannelDO ↔ Channel（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwChannelTranslator {

    private GwChannelTranslator() {
    }

    public static Channel toEntity(GwChannelDO d) {
        if (d == null) return null;
        Channel e = new Channel();
        e.setId(d.getId());
        e.setCode(d.getCode());
        e.setName(d.getName());
        e.setProvider(d.getProvider());
        e.setBaseUrl(d.getBaseUrl());
        e.setTimeoutMs(d.getTimeoutMs());
        e.setCredentialMode(d.getCredentialMode());
        e.setCredentialRef(d.getCredentialRef());
        e.setCredentialCipher(d.getCredentialCipher());
        e.setStatus(d.getStatus());
        e.setExtra(d.getExtra());
        e.setCreatedAt(d.getCreatedAt());
        e.setUpdatedAt(d.getUpdatedAt());
        return e;
    }

    public static GwChannelDO toDo(Channel e) {
        if (e == null) return null;
        GwChannelDO d = new GwChannelDO();
        d.setId(e.getId());
        d.setCode(e.getCode());
        d.setName(e.getName());
        d.setProvider(e.getProvider());
        d.setBaseUrl(e.getBaseUrl());
        d.setTimeoutMs(e.getTimeoutMs());
        d.setCredentialMode(e.getCredentialMode());
        d.setCredentialRef(e.getCredentialRef());
        d.setCredentialCipher(e.getCredentialCipher());
        d.setStatus(e.getStatus());
        d.setExtra(e.getExtra());
        d.setCreatedAt(e.getCreatedAt());
        d.setUpdatedAt(e.getUpdatedAt());
        return d;
    }
}

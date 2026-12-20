package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.LoginIdentity;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwLoginIdentityDO;

/**
 * DO ↔ 领域实体转换器：GwLoginIdentityDO ↔ LoginIdentity。
 */
public final class GwLoginIdentityTranslator {

    private GwLoginIdentityTranslator() {
    }

    public static LoginIdentity toEntity(GwLoginIdentityDO d) {
        if (d == null) return null;
        LoginIdentity e = new LoginIdentity();
        e.setId(d.getId());
        e.setMemberId(d.getMemberId());
        e.setSource(d.getSource());
        e.setExternalId(d.getExternalId());
        e.setExternalUnionId(d.getExternalUnionId());
        e.setDisplayName(d.getDisplayName());
        e.setCreatedAt(d.getCreatedAt());
        return e;
    }

    public static GwLoginIdentityDO toDo(LoginIdentity e) {
        if (e == null) return null;
        GwLoginIdentityDO d = new GwLoginIdentityDO();
        d.setId(e.getId());
        d.setMemberId(e.getMemberId());
        d.setSource(e.getSource());
        d.setExternalId(e.getExternalId());
        d.setExternalUnionId(e.getExternalUnionId());
        d.setDisplayName(e.getDisplayName());
        d.setCreatedAt(e.getCreatedAt());
        return d;
    }
}

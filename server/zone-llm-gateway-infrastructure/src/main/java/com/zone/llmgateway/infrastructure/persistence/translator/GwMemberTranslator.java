package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwMemberDO;

/**
 * DO ↔ 领域实体转换器：GwMemberDO ↔ Member。
 */
public final class GwMemberTranslator {

    private GwMemberTranslator() {
    }

    public static Member toEntity(GwMemberDO d) {
        if (d == null) return null;
        Member e = new Member();
        e.setId(d.getId());
        e.setUsername(d.getUsername());
        e.setName(d.getName());
        e.setPhone(d.getPhone());
        e.setEmail(d.getEmail());
        e.setPasswordHash(d.getPasswordHash());
        e.setGlobalRole(d.getGlobalRole());
        e.setStatus(d.getStatus());
        e.setSource(d.getSource());
        e.setLastLoginAt(d.getLastLoginAt());
        e.setCreatedAt(d.getCreatedAt());
        e.setUpdatedAt(d.getUpdatedAt());
        return e;
    }

    public static GwMemberDO toDo(Member e) {
        if (e == null) return null;
        GwMemberDO d = new GwMemberDO();
        d.setId(e.getId());
        d.setUsername(e.getUsername());
        d.setName(e.getName());
        d.setPhone(e.getPhone());
        d.setEmail(e.getEmail());
        d.setPasswordHash(e.getPasswordHash());
        d.setGlobalRole(e.getGlobalRole());
        d.setStatus(e.getStatus());
        d.setSource(e.getSource());
        d.setLastLoginAt(e.getLastLoginAt());
        d.setCreatedAt(e.getCreatedAt());
        d.setUpdatedAt(e.getUpdatedAt());
        return d;
    }
}

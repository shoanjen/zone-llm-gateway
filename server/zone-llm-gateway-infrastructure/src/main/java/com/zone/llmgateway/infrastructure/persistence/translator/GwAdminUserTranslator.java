package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.AdminUser;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAdminUserDO;

/**
 * DO ↔ 领域实体转换器：GwAdminUserDO ↔ AdminUser（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwAdminUserTranslator {

    private GwAdminUserTranslator() {
    }

    public static AdminUser toEntity(GwAdminUserDO d) {
        if (d == null) return null;
        AdminUser e = new AdminUser();
        e.setId(d.getId());
        e.setUsername(d.getUsername());
        e.setPasswordHash(d.getPasswordHash());
        e.setStatus(d.getStatus());
        e.setLastLoginAt(d.getLastLoginAt());
        return e;
    }

    public static GwAdminUserDO toDo(AdminUser e) {
        if (e == null) return null;
        GwAdminUserDO d = new GwAdminUserDO();
        d.setId(e.getId());
        d.setUsername(e.getUsername());
        d.setPasswordHash(e.getPasswordHash());
        d.setStatus(e.getStatus());
        d.setLastLoginAt(e.getLastLoginAt());
        return d;
    }
}

package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.AuditLog;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAuditLogDO;

/**
 * DO ↔ 领域实体转换器：GwAuditLogDO ↔ AuditLog（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwAuditLogTranslator {

    private GwAuditLogTranslator() {
    }

    public static AuditLog toEntity(GwAuditLogDO d) {
        if (d == null) return null;
        AuditLog e = new AuditLog();
        e.setId(d.getId());
        e.setAdminUserId(d.getAdminUserId());
        e.setUsername(d.getUsername());
        e.setAction(d.getAction());
        e.setResourceType(d.getResourceType());
        e.setResourceId(d.getResourceId());
        e.setBeforeJson(d.getBeforeJson());
        e.setAfterJson(d.getAfterJson());
        e.setIp(d.getIp());
        e.setCreatedAt(d.getCreatedAt());
        return e;
    }

    public static GwAuditLogDO toDo(AuditLog e) {
        if (e == null) return null;
        GwAuditLogDO d = new GwAuditLogDO();
        d.setId(e.getId());
        d.setAdminUserId(e.getAdminUserId());
        d.setUsername(e.getUsername());
        d.setAction(e.getAction());
        d.setResourceType(e.getResourceType());
        d.setResourceId(e.getResourceId());
        d.setBeforeJson(e.getBeforeJson());
        d.setAfterJson(e.getAfterJson());
        d.setIp(e.getIp());
        d.setCreatedAt(e.getCreatedAt());
        return d;
    }
}

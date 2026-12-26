package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.AuditRecord;
import com.zone.llmgateway.domain.valueobject.AuditEntry;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAdminAuditDO;

/**
 * DO ↔ 领域实体转换器：GwAdminAuditDO ↔ AuditRecord（批 4，纯字段映射无 JSON 载荷）。
 */
public final class GwAdminAuditTranslator {

    private GwAdminAuditTranslator() {
    }

    public static AuditRecord toEntity(GwAdminAuditDO d) {
        if (d == null) {
            return null;
        }
        AuditRecord e = new AuditRecord();
        e.setId(d.getId());
        e.setCreatedAt(d.getCreatedAt());
        e.setActorMemberId(d.getActorMemberId());
        e.setActorName(d.getActorName());
        e.setActorKind(d.getActorKind());
        e.setAction(d.getAction());
        e.setResourceType(d.getResourceType());
        e.setResourceId(d.getResourceId());
        e.setSummary(d.getSummary());
        e.setResult(d.getResult());
        e.setCode(d.getCode());
        e.setClientIp(d.getClientIp());
        e.setTraceId(d.getTraceId());
        e.setReqId(d.getReqId());
        return e;
    }

    /**
     * 写入侧载荷（AuditEntry）→ 台账行（AuditRecord）：actorKind 缺省 MEMBER；created_at 留空由库时间生成。
     */
    public static AuditRecord toRecord(AuditEntry entry) {
        if (entry == null) {
            return null;
        }
        AuditRecord e = new AuditRecord();
        e.setActorMemberId(entry.actorMemberId());
        e.setActorName(entry.actorName());
        e.setActorKind(entry.actorKind() == null ? AuditEntry.KIND_MEMBER : entry.actorKind());
        e.setAction(entry.action());
        e.setResourceType(entry.resourceType());
        e.setResourceId(entry.resourceId());
        e.setSummary(entry.summary());
        e.setResult(entry.result());
        e.setCode(entry.code());
        e.setClientIp(entry.clientIp());
        e.setTraceId(entry.traceId());
        e.setReqId(entry.reqId());
        return e;
    }

    public static GwAdminAuditDO toDO(AuditRecord e) {
        if (e == null) {
            return null;
        }
        GwAdminAuditDO d = new GwAdminAuditDO();
        d.setId(e.getId());
        d.setCreatedAt(e.getCreatedAt());
        d.setActorMemberId(e.getActorMemberId());
        d.setActorName(e.getActorName());
        d.setActorKind(e.getActorKind());
        d.setAction(e.getAction());
        d.setResourceType(e.getResourceType());
        d.setResourceId(e.getResourceId());
        d.setSummary(e.getSummary());
        d.setResult(e.getResult());
        d.setCode(e.getCode());
        d.setClientIp(e.getClientIp());
        d.setTraceId(e.getTraceId());
        d.setReqId(e.getReqId());
        return d;
    }
}

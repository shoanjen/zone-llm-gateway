package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.QuotaCheckpoint;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwQuotaCheckpointDO;

/**
 * DO ↔ 领域实体转换器：GwQuotaCheckpointDO ↔ QuotaCheckpoint（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwQuotaCheckpointTranslator {

    private GwQuotaCheckpointTranslator() {
    }

    public static QuotaCheckpoint toEntity(GwQuotaCheckpointDO d) {
        if (d == null) return null;
        QuotaCheckpoint e = new QuotaCheckpoint();
        e.setId(d.getId());
        e.setAppId(d.getAppId());
        e.setPeriodType(d.getPeriodType());
        e.setPeriod(d.getPeriod());
        e.setTokensUsed(d.getTokensUsed());
        e.setUpdatedAt(d.getUpdatedAt());
        return e;
    }

    public static GwQuotaCheckpointDO toDo(QuotaCheckpoint e) {
        if (e == null) return null;
        GwQuotaCheckpointDO d = new GwQuotaCheckpointDO();
        d.setId(e.getId());
        d.setAppId(e.getAppId());
        d.setPeriodType(e.getPeriodType());
        d.setPeriod(e.getPeriod());
        d.setTokensUsed(e.getTokensUsed());
        d.setUpdatedAt(e.getUpdatedAt());
        return d;
    }
}

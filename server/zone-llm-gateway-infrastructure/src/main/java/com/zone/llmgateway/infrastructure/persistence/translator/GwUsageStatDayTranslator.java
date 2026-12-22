package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;

/**
 * DO ↔ 领域实体转换器：GwUsageStatDayDO ↔ UsageStatDay（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwUsageStatDayTranslator {

    private GwUsageStatDayTranslator() {
    }

    public static UsageStatDay toEntity(GwUsageStatDayDO d) {
        if (d == null) return null;
        UsageStatDay e = new UsageStatDay();
        e.setId(d.getId());
        e.setStatDate(d.getStatDate());
        e.setAppId(d.getAppId());
        e.setAlias(d.getAlias());
        e.setChannelId(d.getChannelId());
        e.setKeyId(d.getKeyId());
        e.setOwnerMemberId(d.getOwnerMemberId());
        e.setRequestCount(d.getRequestCount());
        e.setSuccessCount(d.getSuccessCount());
        e.setPromptTokens(d.getPromptTokens());
        e.setCompletionTokens(d.getCompletionTokens());
        e.setTotalTokens(d.getTotalTokens());
        e.setCost(d.getCost());
        e.setTtftAvgMs(d.getTtftAvgMs());
        e.setLatencyAvgMs(d.getLatencyAvgMs());
        return e;
    }

    public static GwUsageStatDayDO toDo(UsageStatDay e) {
        if (e == null) return null;
        GwUsageStatDayDO d = new GwUsageStatDayDO();
        d.setId(e.getId());
        d.setStatDate(e.getStatDate());
        d.setAppId(e.getAppId());
        d.setAlias(e.getAlias());
        d.setChannelId(e.getChannelId());
        d.setKeyId(e.getKeyId());
        d.setOwnerMemberId(e.getOwnerMemberId());
        d.setRequestCount(e.getRequestCount());
        d.setSuccessCount(e.getSuccessCount());
        d.setPromptTokens(e.getPromptTokens());
        d.setCompletionTokens(e.getCompletionTokens());
        d.setTotalTokens(e.getTotalTokens());
        d.setCost(e.getCost());
        d.setTtftAvgMs(e.getTtftAvgMs());
        d.setLatencyAvgMs(e.getLatencyAvgMs());
        return d;
    }
}

package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.RequestLog;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRequestLogDO;

/**
 * DO ↔ 领域实体转换器：GwRequestLogDO ↔ RequestLog（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwRequestLogTranslator {

    private GwRequestLogTranslator() {
    }

    public static RequestLog toEntity(GwRequestLogDO d) {
        if (d == null) return null;
        RequestLog e = new RequestLog();
        e.setId(d.getId());
        e.setTraceId(d.getTraceId());
        e.setAppId(d.getAppId());
        e.setApiKeyId(d.getApiKeyId());
        e.setClientIp(d.getClientIp());
        e.setAlias(d.getAlias());
        e.setRouteId(d.getRouteId());
        e.setRouteSource(d.getRouteSource());
        e.setChannelId(d.getChannelId());
        e.setUpstreamModel(d.getUpstreamModel());
        e.setHttpStatus(d.getHttpStatus());
        e.setGwCode(d.getGwCode());
        e.setPromptTokens(d.getPromptTokens());
        e.setCompletionTokens(d.getCompletionTokens());
        e.setTotalTokens(d.getTotalTokens());
        e.setEstimated(d.getEstimated());
        e.setCost(d.getCost());
        e.setTtftMs(d.getTtftMs());
        e.setLatencyMs(d.getLatencyMs());
        e.setRetried(d.getRetried());
        e.setAttemptsJson(d.getAttemptsJson());
        e.setSummary(d.getSummary());
        e.setCreatedAt(d.getCreatedAt());
        return e;
    }

    public static GwRequestLogDO toDo(RequestLog e) {
        if (e == null) return null;
        GwRequestLogDO d = new GwRequestLogDO();
        d.setId(e.getId());
        d.setTraceId(e.getTraceId());
        d.setAppId(e.getAppId());
        d.setApiKeyId(e.getApiKeyId());
        d.setClientIp(e.getClientIp());
        d.setAlias(e.getAlias());
        d.setRouteId(e.getRouteId());
        d.setRouteSource(e.getRouteSource());
        d.setChannelId(e.getChannelId());
        d.setUpstreamModel(e.getUpstreamModel());
        d.setHttpStatus(e.getHttpStatus());
        d.setGwCode(e.getGwCode());
        d.setPromptTokens(e.getPromptTokens());
        d.setCompletionTokens(e.getCompletionTokens());
        d.setTotalTokens(e.getTotalTokens());
        d.setEstimated(e.getEstimated());
        d.setCost(e.getCost());
        d.setTtftMs(e.getTtftMs());
        d.setLatencyMs(e.getLatencyMs());
        d.setRetried(e.getRetried());
        d.setAttemptsJson(e.getAttemptsJson());
        d.setSummary(e.getSummary());
        d.setCreatedAt(e.getCreatedAt());
        return d;
    }
}

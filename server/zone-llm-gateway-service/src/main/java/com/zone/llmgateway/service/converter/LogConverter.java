package com.zone.llmgateway.service.converter;

import com.zone.llmgateway.domain.entity.AuditLog;
import com.zone.llmgateway.domain.entity.RequestLog;
import com.zone.llmgateway.service.response.AuditLogRes;
import com.zone.llmgateway.service.response.LogDetailRes;
import com.zone.llmgateway.service.response.RequestLogRes;
import org.springframework.stereotype.Component;

/**
 * RequestLog / AuditLog 实体 → 调用日志与审计 Res。
 */
@Component
public class LogConverter {

    public RequestLogRes toLogRes(RequestLog l) {
        return new RequestLogRes(l.getId(), l.getTraceId(), l.getAppId(), l.getApiKeyId(), l.getClientIp(),
                l.getAlias(), l.getRouteId(), l.getRouteSource(), l.getChannelId(), l.getUpstreamModel(),
                l.getHttpStatus(), l.getGwCode(), l.getPromptTokens(), l.getCompletionTokens(), l.getTotalTokens(),
                l.getEstimated(), l.getCost(), l.getTtftMs(), l.getLatencyMs(), l.getRetried(), l.getAttemptsJson(),
                l.getSummary(), l.isSuccess(), l.getCreatedAt());
    }

    public LogDetailRes toDetailRes(RequestLog l, String curl) {
        return new LogDetailRes(toLogRes(l), curl);
    }

    public AuditLogRes toAuditRes(AuditLog a) {
        return new AuditLogRes(a.getId(), a.getAdminUserId(), a.getUsername(), a.getAction(), a.getResourceType(),
                a.getResourceId(), a.getBeforeJson(), a.getAfterJson(), a.getIp(), a.getCreatedAt());
    }
}

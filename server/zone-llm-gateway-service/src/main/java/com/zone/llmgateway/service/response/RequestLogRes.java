package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record RequestLogRes(Long id, String traceId, Long appId, Long apiKeyId, String clientIp, String alias,
                            Long routeId, String routeSource, Long channelId, String upstreamModel, Integer httpStatus,
                            String gwCode, Integer promptTokens, Integer completionTokens, Integer totalTokens,
                            Integer estimated, java.math.BigDecimal cost, Integer ttftMs, Integer latencyMs,
                            Integer retried, String attemptsJson, String summary, Boolean success,
                            java.time.LocalDateTime createdAt) {
}

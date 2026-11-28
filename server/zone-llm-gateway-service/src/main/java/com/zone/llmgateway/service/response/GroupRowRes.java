package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record GroupRowRes(Object key, int requests, int success, long promptTokens, long completionTokens, long tokens,
                          java.math.BigDecimal cost, double latencyAvgMs) {
}

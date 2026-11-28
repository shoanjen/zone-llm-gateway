package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record TrendPointRes(String date, int requests, long tokens, java.math.BigDecimal cost, long errors) {
}

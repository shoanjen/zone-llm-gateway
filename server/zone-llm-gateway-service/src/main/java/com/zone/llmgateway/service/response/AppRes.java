package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record AppRes(Long id, String appCode, String name, Integer status, Integer qpmLimit, Integer concurrencyLimit,
                     Long dailyTokenQuota, Long monthlyTokenQuota, Long defaultRouteId, String defaultRouteAlias,
                     String defaultRouteName, Long keyCount, String remark) {
}

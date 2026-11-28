package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record RouteTargetRes(Long id, Long routeId, Long channelId, Long modelId, Integer priority, Integer weight,
                             Integer degraded, Integer enabled) {
}

package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record ProbeRes(Long channelId, String code, Boolean online, String reason, Long latencyMs) {
}

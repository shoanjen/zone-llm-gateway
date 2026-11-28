package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record MonitorChannelRes(Long channelId, String code, String name, String provider, String health,
                                Integer windowSamples, Integer windowFails, Long blacklistTtlSec,
                                String blacklistReason) {
}

package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record ChannelRes(Long id, String code, String name, String provider, String baseUrl, Integer timeoutMs,
                         String credentialMode, String credentialRef, String credentialMasked, Integer status,
                         String extra, java.time.LocalDateTime createdAt, java.time.LocalDateTime updatedAt) {
}

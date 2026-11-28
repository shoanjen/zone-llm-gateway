package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record ProviderRes(Long id, String code, String displayName, String adapter, String baseUrl, String envKey,
                          Integer status, boolean enabled, String remark, java.time.LocalDateTime createdAt,
                          java.time.LocalDateTime updatedAt) {
}

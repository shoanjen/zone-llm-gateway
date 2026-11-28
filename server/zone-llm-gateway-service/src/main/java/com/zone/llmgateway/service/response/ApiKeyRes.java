package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record ApiKeyRes(Long id, Long appId, String name, String keyDisplay, Integer status, Long routeId,
                        String routeAlias, String routeName, String owner, java.time.LocalDateTime expireAt,
                        java.time.LocalDateTime lastUsedAt, java.time.LocalDateTime createdAt) {
}

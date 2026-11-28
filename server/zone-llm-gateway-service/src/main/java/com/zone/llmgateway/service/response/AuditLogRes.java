package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record AuditLogRes(Long id, Long adminUserId, String username, String action, String resourceType,
                          String resourceId, String beforeJson, String afterJson, String ip,
                          java.time.LocalDateTime createdAt) {
}

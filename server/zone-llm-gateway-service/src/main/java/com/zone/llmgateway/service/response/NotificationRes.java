package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record NotificationRes(Long id, String level, String type, String title, String content, String resourceType,
                              String resourceId, Integer readStatus, boolean unread, java.time.LocalDateTime createdAt,
                              java.time.LocalDateTime readAt) {
}

package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "通知出参")
public record NotificationRes(
            @Schema(description = "通知 id") Long id,
            @Schema(description = "级别") String level,
            @Schema(description = "类型（quota/error_rate/balance/health）") String type,
            @Schema(description = "标题") String title,
            @Schema(description = "内容") String content,
            @Schema(description = "资源类型") String resourceType,
            @Schema(description = "资源 id") String resourceId,
            @Schema(description = "已读状态（1 已读 0 未读）") Integer readStatus,
            @Schema(description = "是否未读") boolean unread,
            @Schema(description = "创建时间") java.time.LocalDateTime createdAt,
            @Schema(description = "已读时间") java.time.LocalDateTime readAt) {
}

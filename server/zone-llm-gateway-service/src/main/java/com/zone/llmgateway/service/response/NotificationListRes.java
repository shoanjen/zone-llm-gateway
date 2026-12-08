package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "通知列表出参")
public record NotificationListRes(
            @Schema(description = "通知列表") java.util.List<NotificationRes> records,
            @Schema(description = "未读数") long unread) {
}

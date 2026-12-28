package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 审计列表行（批 4 US2，data-model §3 派生模型）：列表=全要素但 summary 仅摘要（detail 才有全文）。
 */
@Schema(description = "审计列表行")
public record AuditRowRes(
        @Schema(description = "审计 id") Long id,
        @Schema(description = "时间（库时间 DATETIME(3)）") LocalDateTime createdAt,
        @Schema(description = "操作者名（SYSTEM 行=作业名）") String actorName,
        @Schema(description = "MEMBER / SYSTEM") String actorKind,
        @Schema(description = "操作成员 id（SYSTEM 行 null）") Long actorMemberId,
        @Schema(description = "动作") String action,
        @Schema(description = "资源类型") String resourceType,
        @Schema(description = "资源定位") String resourceId,
        @Schema(description = "载荷摘要（掩码后，≤120 字符）") String summaryBrief,
        @Schema(description = "OK / FAIL") String result,
        @Schema(description = "失败码；成功 null") String code,
        @Schema(description = "traceId（平台互查锚）") String traceId) {
}

package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 审计明细（批 4 US2，data-model §3）：summary 全量 + ip/req 等全要素；只读无改删。
 */
@Schema(description = "审计明细")
public record AuditDetailRes(
        @Schema(description = "审计 id") Long id,
        @Schema(description = "时间") LocalDateTime createdAt,
        @Schema(description = "操作成员 id（SYSTEM null）") Long actorMemberId,
        @Schema(description = "操作者名") String actorName,
        @Schema(description = "MEMBER / SYSTEM") String actorKind,
        @Schema(description = "动作") String action,
        @Schema(description = "资源类型") String resourceType,
        @Schema(description = "资源定位") String resourceId,
        @Schema(description = "载荷摘要（掩码后全文）") String summary,
        @Schema(description = "OK / FAIL") String result,
        @Schema(description = "失败码") String code,
        @Schema(description = "客户端 IP") String clientIp,
        @Schema(description = "traceId") String traceId,
        @Schema(description = "reqId") String reqId) {
}

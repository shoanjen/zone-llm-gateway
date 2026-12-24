package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 申请单行（批 3b）：审批台/我的申请共用。
 */
@Schema(description = "申请单行")
public record ApprovalRowRes(
        @Schema(description = "申请 id") Long id,
        @Schema(description = "类型 KEY_ISSUE/QUOTA_INCREASE") String type,
        @Schema(description = "项目 id") Long appId,
        @Schema(description = "项目名") String appName,
        @Schema(description = "团队 id") Long teamId,
        @Schema(description = "申请人 id") Long applicantMemberId,
        @Schema(description = "申请人展示名") String applicantName,
        @Schema(description = "状态") String status,
        @Schema(description = "接入明文是否已领取") boolean claimed,
        @Schema(description = "载荷（掩码后回显；提额含现值→期望值）") Map<String, Object> payload,
        @Schema(description = "审批人展示名") String approverName,
        @Schema(description = "决策时刻") LocalDateTime decidedAt,
        @Schema(description = "驳回理由") String rejectReason,
        @Schema(description = "领取窗口截止") LocalDateTime claimExpireAt,
        @Schema(description = "提交时刻") LocalDateTime createdAt) {
}

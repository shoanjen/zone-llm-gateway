package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 审批门槛回显（批 3b US3）。
 */
@Schema(description = "审批门槛回显")
public record AppApprovalPolicyRes(
        @Schema(description = "项目 id") Long appId,
        @Schema(description = "新密钥签发需审批") boolean keyIssue,
        @Schema(description = "提额需审批") boolean quotaIncrease) {
}

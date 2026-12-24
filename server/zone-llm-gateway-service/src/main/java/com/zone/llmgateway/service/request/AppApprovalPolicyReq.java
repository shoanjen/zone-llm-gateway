package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 审批门槛配置请求（批 3b US3）：null=保持现值。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "审批门槛配置请求")
public class AppApprovalPolicyReq extends BaseRequest {

    @NotNull(message = "appId 必填")
    @Schema(description = "项目 id")
    private Long appId;

    @Min(value = 0, message = "0/1")
    @Max(value = 1, message = "0/1")
    @Schema(description = "新密钥签发需审批（null=保持）")
    private Boolean keyIssue;

    @Min(value = 0, message = "0/1")
    @Max(value = 1, message = "0/1")
    @Schema(description = "提额需审批（null=保持）")
    private Boolean quotaIncrease;
}

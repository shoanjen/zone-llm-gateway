package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 审批门槛配置请求（批 3b US3）：null=保持现值。
 * 注意：Boolean 字段禁挂 @Min/@Max（Hibernate Validator HV000030——无 Boolean 校验器，
 * @Valid 期即抛 UnexpectedTypeException 落 SYS 兜底，浏览器实弹抓出）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "审批门槛配置请求")
public class AppApprovalPolicyReq extends BaseRequest {

    @NotNull(message = "appId 必填")
    @Schema(description = "项目 id")
    private Long appId;

    @Schema(description = "新密钥签发需审批（null=保持）")
    private Boolean keyIssue;

    @Schema(description = "提额需审批（null=保持）")
    private Boolean quotaIncrease;
}

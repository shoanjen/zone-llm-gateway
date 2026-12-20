package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 解绑登录身份请求（解绑后该外部身份再登录将按合并规则重新裁决）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "解绑登录身份请求")
public class UnbindIdentityReq extends BaseRequest {

    @NotNull(message = "memberId 必填")
    @Schema(description = "成员 id")
    private Long memberId;

    @NotNull(message = "identityId 必填")
    @Schema(description = "登录身份 id")
    private Long identityId;
}

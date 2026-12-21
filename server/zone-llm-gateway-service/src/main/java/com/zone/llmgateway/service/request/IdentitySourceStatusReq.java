package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 身份源启停请求（即时生效，FR-019）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "身份源启停请求")
public class IdentitySourceStatusReq extends BaseRequest {

    @NotBlank(message = "type 必填")
    @Schema(description = "身份源类型")
    private String type;

    @NotNull(message = "enabled 必填")
    @Schema(description = "目标状态")
    private Boolean enabled;
}

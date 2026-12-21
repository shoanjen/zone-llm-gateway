package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 身份源连通性探测请求。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "身份源探测请求")
public class IdentitySourceTestReq extends BaseRequest {

    @NotBlank(message = "type 必填")
    @Schema(description = "身份源类型（FEISHU/WECOM/DINGTALK）")
    private String type;
}

package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 驳回请求（理由必填，批 3b FR-002）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "驳回请求")
public class ApprovalRejectReq extends BaseRequest {

    @NotNull(message = "id 必填")
    @Schema(description = "申请单 id")
    private Long id;

    @NotBlank(message = "驳回理由必填")
    @Size(max = 256, message = "理由不超过 256 字符")
    @Schema(description = "驳回理由（展示给申请人）")
    private String reason;
}

package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 审批动作通用请求（批准/撤回/领取，批 3b）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "审批动作请求")
public class ApprovalActReq extends BaseRequest {

    @NotNull(message = "id 必填")
    @Schema(description = "申请单 id")
    private Long id;
}

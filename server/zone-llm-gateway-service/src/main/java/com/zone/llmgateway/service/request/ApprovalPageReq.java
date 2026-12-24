package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 审批台分页请求（批 3b US4）：类型/项目/状态筛选，范围由角色裁决。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "审批台分页请求")
public class ApprovalPageReq extends PageReq {

    @Pattern(regexp = "|KEY_ISSUE|QUOTA_INCREASE", message = "type 须为 KEY_ISSUE/QUOTA_INCREASE")
    @Schema(description = "类型过滤（空=全部）")
    private String type;

    @Schema(description = "项目过滤（可空）")
    private Long appId;

    @Pattern(regexp = "|PENDING|APPROVED|REJECTED|CANCELLED|EXPIRED", message = "status 须为五态之一")
    @Schema(description = "状态过滤（缺省 PENDING）")
    private String status;
}

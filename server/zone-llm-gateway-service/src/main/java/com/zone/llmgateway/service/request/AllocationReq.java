package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 成本分摊请求（批 3a US2）：区间 + 分组维度（TEAM/APP/MEMBER）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "成本分摊请求")
public class AllocationReq extends RangeReq {

    @NotBlank(message = "groupBy 必填")
    @Pattern(regexp = "TEAM|APP|MEMBER", message = "groupBy 须为 TEAM/APP/MEMBER")
    @Schema(description = "分组维度：TEAM 团队 / APP 项目 / MEMBER 成员", example = "TEAM")
    private String groupBy;
}

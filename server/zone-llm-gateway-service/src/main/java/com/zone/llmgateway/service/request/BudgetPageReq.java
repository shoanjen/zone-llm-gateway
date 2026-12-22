package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 预算列表分页请求（批 3a US3）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "预算列表分页请求")
public class BudgetPageReq extends PageReq {

    @Pattern(regexp = "|TEAM|APP", message = "targetType 须为 TEAM/APP")
    @Schema(description = "可选：目标类型过滤")
    private String targetType;

    @Schema(description = "可选：目标名/编码模糊")
    private String keyword;
}

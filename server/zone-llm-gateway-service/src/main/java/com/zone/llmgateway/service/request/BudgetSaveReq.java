package com.zone.llmgateway.service.request;

import com.zone.middleware.common.request.BaseRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 预算保存请求（批 3a US3）：null 字段保持现值；budgetLimit=-1 为解限哨兵（落库 null）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "预算保存请求")
public class BudgetSaveReq extends BaseRequest {

    @NotBlank(message = "targetType 必填")
    @Pattern(regexp = "TEAM|APP", message = "targetType 须为 TEAM/APP")
    @Schema(description = "目标类型：TEAM/APP")
    private String targetType;

    @NotNull(message = "targetId 必填")
    @Schema(description = "目标 id")
    private Long targetId;

    @DecimalMin(value = "-1", message = "budgetLimit 须 ≥ -1（-1=解限）")
    @Schema(description = "月度预算（元）；-1=解除预算；null=保持现值")
    private BigDecimal budgetLimit;

    @Min(value = 1, message = "alertPct 须 ≥ 1")
    @Max(value = 100, message = "alertPct 须 ≤ 100")
    @Schema(description = "预警阈值百分比（null=保持现值/缺省 80）")
    private Integer alertPct;

    @Schema(description = "超预算硬停（null=保持现值）")
    private Boolean hardStop;
}

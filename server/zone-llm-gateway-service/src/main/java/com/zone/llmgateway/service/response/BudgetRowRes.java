package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

/**
 * 预算行（批 3a US3）：配置 + 当月实时用量与三态灯。
 */
@Schema(description = "预算行")
public record BudgetRowRes(
        @Schema(description = "目标类型 TEAM/APP") String targetType,
        @Schema(description = "目标 id") long targetId,
        @Schema(description = "目标名") String targetName,
        @Schema(description = "月度预算（元，null=未设）") BigDecimal budgetLimit,
        @Schema(description = "预警阈值百分比") int alertPct,
        @Schema(description = "超预算硬停") boolean hardStop,
        @Schema(description = "本月已用成本（元）") BigDecimal monthUsed,
        @Schema(description = "已用占预算比（0-1，未设预算 null）") BigDecimal ratio,
        @Schema(description = "状态：NONE/NORMAL/WATCH/OVER") String status,
        @Schema(description = "账期（yyyy-MM）") String month) {
}

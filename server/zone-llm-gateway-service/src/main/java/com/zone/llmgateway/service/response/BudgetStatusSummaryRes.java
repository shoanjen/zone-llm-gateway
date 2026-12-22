package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 预算状态汇总（批 3a US3，总览页预算条数据源）：触阈/超支计数 + 概览项。
 */
@Schema(description = "预算状态汇总")
public record BudgetStatusSummaryRes(
        @Schema(description = "触阈（WATCH）对象数") int watchCount,
        @Schema(description = "超支（OVER）对象数") int overCount,
        @Schema(description = "预算行（成本降序，仅设有预算的对象）") List<BudgetRowRes> items) {
}

package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

/**
 * 成本分摊行（批 3a US2）：对象 × 区间用量与成本 × 占比（分母=合计含未归因）。
 */
@Schema(description = "成本分摊行")
public record AllocationRowRes(
        @Schema(description = "对象 id（未归因/合计行为 null）") Long targetId,
        @Schema(description = "对象名") String targetName,
        @Schema(description = "上级名（成员维度=主团队等，可空）") String parentName,
        @Schema(description = "调用数") long requestCount,
        @Schema(description = "成功数") long successCount,
        @Schema(description = "tokens 合计") long totalTokens,
        @Schema(description = "成本合计（元）") BigDecimal cost,
        @Schema(description = "成本占比（0-1）") BigDecimal ratio) {
}

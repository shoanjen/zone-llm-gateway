package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

/**
 * 成员维度用量行（批 3a US1）：按事件时刻归属成员快照聚合。
 *
 * @param memberId     成员 id
 * @param name         成员名
 * @param requestCount 调用数
 * @param successCount 成功数
 * @param totalTokens  tokens 合计
 * @param cost         成本合计（元）
 * @param ratio        成本占比（0-1，两位内精度由前端呈现）
 */
@Schema(description = "成员维度用量行")
public record MemberUsageRowRes(
        @Schema(description = "成员 id") long memberId,
        @Schema(description = "成员名") String name,
        @Schema(description = "调用数") long requestCount,
        @Schema(description = "成功数") long successCount,
        @Schema(description = "tokens 合计") long totalTokens,
        @Schema(description = "成本合计（元）") BigDecimal cost,
        @Schema(description = "成本占比（0-1）") BigDecimal ratio) {
}

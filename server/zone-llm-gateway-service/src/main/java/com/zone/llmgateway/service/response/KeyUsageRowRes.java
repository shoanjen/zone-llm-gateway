package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

/**
 * 密钥维度明细行（批 3a US1/US4）：用量 + 限额状态；已删除密钥按归属快照回退展示。
 */
@Schema(description = "密钥维度明细行")
public record KeyUsageRowRes(
        @Schema(description = "密钥 id") long keyId,
        @Schema(description = "密钥名（已删除回退「已删除密钥 #id」）") String keyName,
        @Schema(description = "掩码（head…tail）") String maskedPrefix,
        @Schema(description = "归属成员 id（快照，可空）") Long memberId,
        @Schema(description = "归属成员名（可空）") String memberName,
        @Schema(description = "应用 id") Long appId,
        @Schema(description = "应用名") String appName,
        @Schema(description = "区间调用数") long requestCount,
        @Schema(description = "区间成功数") long successCount,
        @Schema(description = "区间 tokens") long totalTokens,
        @Schema(description = "区间成本（元）") BigDecimal cost,
        @Schema(description = "每分钟上限（null=不设限）") Integer qpmLimit,
        @Schema(description = "并发上限（null=不设限）") Integer concurrencyLimit,
        @Schema(description = "每日 token 上限（null=不设限）") Long dailyTokenQuota,
        @Schema(description = "今日 tokens（日账口径）") long todayTokens,
        @Schema(description = "密钥状态（1启用 0停用，已删除 null）") Integer status) {
}

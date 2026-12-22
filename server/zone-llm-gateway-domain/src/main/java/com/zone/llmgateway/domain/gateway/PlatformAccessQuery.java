package com.zone.llmgateway.domain.gateway;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 平台 access 流查询防腐接口：
 * 夜间聚合纠偏以 zone-log-platform 的 access 流为明细真源（ClickHouse HTTP）。
 */
public interface PlatformAccessQuery {

    /**
     * 查询指定日的按 应用×别名×渠道×密钥 聚合行（平台侧按 traceId 去重语义，at-least-once 兜底）。
     *
     * @param date 聚合日（本地时区自然日）
     * @return 聚合行列表；平台不可达或查询失败抛定码业务异常（调用方留痕跳过当日纠偏）
     */
    List<AccessDailyRow> dailyAggregation(LocalDate date);

    /**
     * 单日聚合行（口径与 gw_usage_stat_day 列对齐；ttft/latency 为当日均值的平台侧重算）。
     */
    record AccessDailyRow(
            Long appId,
            String alias,
            Long channelId,
            /** 批 3a 归因：事件时刻密钥 id（CH attrs.appKeyId；缺省 0=未归因） */
            Long keyId,
            long requestCount,
            long successCount,
            long promptTokens,
            long completionTokens,
            long totalTokens,
            BigDecimal cost,
            Integer ttftAvgMs,
            Integer latencyAvgMs) {
    }
}

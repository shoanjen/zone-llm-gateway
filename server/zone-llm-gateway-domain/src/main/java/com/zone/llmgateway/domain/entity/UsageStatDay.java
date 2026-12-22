package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 日聚合（应用×别名×渠道×密钥×日；批 3a 归因维）。
 */
@Data
public class UsageStatDay {

    /** 未归因桶的归因列取值（升级前历史/无密钥路径） */
    public static final long UNATTRIBUTED = 0L;

    /** 保留桶：未知模型别名（model_not_found）统计行归一，防随机别名增殖明细（批 3a US5/D7） */
    public static final String UNKNOWN_ALIAS = "_unknown";

    private Long id;

    private LocalDate statDate;
    private Long appId;
    private String alias;
    private Long channelId;
    /** 归因密钥 id；0=未归因桶 */
    private Long keyId;
    /** 事件时刻密钥归属成员快照；0=未归因（移交/停用不改历史） */
    private Long ownerMemberId;
    private Integer requestCount;
    private Integer successCount;
    private Long promptTokens;
    private Long completionTokens;
    private Long totalTokens;
    private BigDecimal cost;
    private Integer ttftAvgMs;
    private Integer latencyAvgMs;

    // ===== 业务规则（自 AggregationService 提炼） =====

    private static long nvl(Long v) {
        return v == null ? 0L : v;
    }

    private static int nvl(Integer v) {
        return v == null ? 0 : v;
    }

    /**
     * 累加一个统计批次的计数（次数/均值维度由聚合服务换算后传入）。
     */
    public void accumulate(int requests, int success, long prompt, long completion, long total,
                           java.math.BigDecimal cost) {
        this.requestCount = nvl(this.requestCount) + requests;
        this.successCount = nvl(this.successCount) + success;
        this.promptTokens = nvl(this.promptTokens) + prompt;
        this.completionTokens = nvl(this.completionTokens) + completion;
        this.totalTokens = nvl(this.totalTokens) + total;
        this.cost = this.cost == null ? cost : this.cost.add(cost == null ? java.math.BigDecimal.ZERO : cost);
    }
}

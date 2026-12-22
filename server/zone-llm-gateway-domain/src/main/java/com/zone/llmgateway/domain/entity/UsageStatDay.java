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

    /** 保留桶：未知模型别名统计行归一，防随机别名增殖明细（批 3a US5/D7/FR-016） */
    public static final String UNKNOWN_ALIAS = "_unknown";

    /**
     * 统计侧别名折叠规则（实时与夜间重算两链共用，防口径漂移）：
     * 空别名、model_not_found 恒折叠；失败行（gwCode 非空且非 ok）别名不在公开别名集内也折叠——
     * 治理类 429/403 拒绝同样可被随机别名刷行（FR-016）。knownAliases null（快照不可得）时保守仅折 model_not_found/空。
     *
     * @param gwCode 行的网关错误码（成功行为空/ok）
     * @param alias 调用方请求别名
     * @param knownAliases 公开模型别名集（路由快照 key 集），null=不可得
     * @return 折叠后入统计别名
     */
    public static String foldAlias(String gwCode, String alias, java.util.Collection<String> knownAliases) {
        if (alias == null || alias.isBlank() || "model_not_found".equals(gwCode)) {
            return UNKNOWN_ALIAS;
        }
        boolean failure = gwCode != null && !gwCode.isBlank() && !"ok".equals(gwCode);
        if (failure && knownAliases != null && !knownAliases.contains(alias)) {
            return UNKNOWN_ALIAS;
        }
        return alias;
    }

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

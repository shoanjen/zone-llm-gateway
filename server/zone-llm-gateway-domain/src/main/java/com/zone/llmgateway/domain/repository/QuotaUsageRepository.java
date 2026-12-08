package com.zone.llmgateway.domain.repository;

/**
 * Token 配额实时用量仓储（FR-15 / spec usage-governance R3/R4）：
 * Redis 实时计数（lg:quota:day|mon:{app}:{period}）+ 每分钟 MySQL checkpoint 落库；
 * Redis 数据丢失从 checkpoint 恢复（SETNX 回填）；Redis 不可用降级本地计数。
 * 配额上限判定规则在 App 实体（withinDailyQuota/withinMonthlyQuota），编排归应用服务。
 */
public interface QuotaUsageRepository {

    int PERIOD_TYPE_DAY = 1;
    int PERIOD_TYPE_MON = 2;

    /**
     * 当前周期已用 token（供控制台进度条与告警）。
     *
     * @param appId 应用 id
     * @param periodType 周期类型：1 日 2 月
     * @return 当前周期已用 token 数
     */
    long usedOf(long appId, int periodType);

    /**
     * 调用成功后累加 tokens（成功才计量；≤0 忽略）。
     *
     * @param appId 应用 id
     * @param tokens 本次累加 token 数
     */
    void record(long appId, long tokens);
}

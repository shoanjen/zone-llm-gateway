package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.UsageStatDay;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/**
 * 用量日聚合仓储（gw_usage_stat_day）。
 */
public interface UsageStatRepository {

    /**
     * 按统计日期区间查询日聚合（含首尾边界）。
     *
     * @param start 起始日期（含）
     * @param end 结束日期（含）
     * @return 日聚合列表，无则空列表
     */
    List<UsageStatDay> listByDateRange(LocalDate start, LocalDate end);

    /**
     * 组织范围内成本合计（预算判定与汇总视图共用；DB 端 SUM，不整表加载）。
     *
     * @param appIds 应用 id 集合（空集合恒返回 0，不发 SQL）
     * @param start 起始日期（含）
     * @param end 结束日期（含）
     * @return 成本合计（无行=0）
     */
    BigDecimal sumCostByApps(Collection<Long> appIds, LocalDate start, LocalDate end);

    /**
     * 单密钥当日 token 合计（密钥日限额判定，日账口径滞后≤1 分钟）。
     *
     * @param keyId 密钥 id
     * @param date 统计日
     * @return 当日 token 合计（无行=0）
     */
    long sumTotalTokensByKey(long keyId, LocalDate date);

    /**
     * 批 32 汇总视图：某归属成员区间内的日账行（门户/成员详情用量汇总真源）。
     *
     * @param ownerMemberId 归属成员 id
     * @param start 起始日（含）
     * @param end 截止日（含）
     * @return 日账行
     */
    List<UsageStatDay> listByOwner(long ownerMemberId, LocalDate start, LocalDate end);
}

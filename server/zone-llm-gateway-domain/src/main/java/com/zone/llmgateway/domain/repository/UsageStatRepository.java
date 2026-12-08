package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.UsageStatDay;

import java.time.LocalDate;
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
}

package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.UsageStatDay;

import java.time.LocalDate;
import java.util.List;

/**
 * 用量日聚合仓储（gw_usage_stat_day）。
 */
public interface UsageStatRepository {

    List<UsageStatDay> listByDateRange(LocalDate start, LocalDate end);
}

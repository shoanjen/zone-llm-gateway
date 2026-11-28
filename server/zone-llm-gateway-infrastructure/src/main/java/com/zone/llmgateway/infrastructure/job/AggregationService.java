package com.zone.llmgateway.infrastructure.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRequestLogDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwRequestLogMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwUsageStatDayMapper;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 聚合跑批（FR-11 / spec usage-governance R7）：
 * 每日 00:05 从明细全量重算昨日聚合（幂等纠偏，成本按明细中的单价快照求和）+ 清理过期明细。
 */
@Service
@RequiredArgsConstructor
public class AggregationService {

    private final GwRequestLogMapper logMapper;
    private final GwUsageStatDayMapper statMapper;
    private final GatewayProperties props;

    @Scheduled(cron = "0 5 0 * * ?", zone = "Asia/Shanghai")
    public void recomputeYesterdayAndCleanup() {
        try {
            recompute(LocalDate.now().minusDays(1));
            cleanupExpired();
        } catch (Exception e) {
            ZoneLog.error("AggregationService", "recomputeYesterdayAndCleanup", "聚合跑批失败: {}", e.toString());
        }
    }

    /**
     * 全量重算指定日的聚合（幂等：先删后插）。
     */
    public void recompute(LocalDate date) {
        LocalDateTime start = date.atStartOfDay();
        LocalDateTime end = date.plusDays(1).atStartOfDay();
        List<GwRequestLogDO> logs = logMapper.selectList(new LambdaQueryWrapper<GwRequestLogDO>()
                .ge(GwRequestLogDO::getCreatedAt, start)
                .lt(GwRequestLogDO::getCreatedAt, end));

        Map<String, GwUsageStatDayDO> grouped = new HashMap<>();
        for (GwRequestLogDO l : logs) {
            String key = l.getAppId() + "|" + l.getAlias() + "|" + l.getChannelId();
            GwUsageStatDayDO row = grouped.computeIfAbsent(key, k -> {
                GwUsageStatDayDO r = new GwUsageStatDayDO();
                r.setStatDate(date);
                r.setAppId(l.getAppId());
                r.setAlias(l.getAlias());
                r.setChannelId(l.getChannelId());
                r.setRequestCount(0);
                r.setSuccessCount(0);
                r.setPromptTokens(0L);
                r.setCompletionTokens(0L);
                r.setTotalTokens(0L);
                r.setCost(BigDecimal.ZERO);
                return r;
            });
            row.setRequestCount(row.getRequestCount() + 1);
            row.setSuccessCount(row.getSuccessCount() + (l.getHttpStatus() < 400 ? 1 : 0));
            row.setPromptTokens(row.getPromptTokens() + nullToZero(l.getPromptTokens()));
            row.setCompletionTokens(row.getCompletionTokens() + nullToZero(l.getCompletionTokens()));
            row.setTotalTokens(row.getTotalTokens() + nullToZero(l.getTotalTokens()));
            if (l.getCost() != null) {
                row.setCost(row.getCost().add(l.getCost()));
            }
            if (l.getLatencyMs() != null) {
                row.setLatencyAvgMs(mergeAvg(row.getLatencyAvgMs(), row.getRequestCount(), l.getLatencyMs()));
            }
            if (l.getTtftMs() != null) {
                row.setTtftAvgMs(mergeAvg(row.getTtftAvgMs(), row.getSuccessCount(), l.getTtftMs()));
            }
        }

        statMapper.delete(new LambdaQueryWrapper<GwUsageStatDayDO>().eq(GwUsageStatDayDO::getStatDate, date));
        for (GwUsageStatDayDO row : new ArrayList<>(grouped.values())) {
            statMapper.insert(row);
        }
        ZoneLog.info("AggregationService", "recompute", "聚合重算完成 date={} rows={} logs={}", date, grouped.size(), logs.size());
    }

    private void cleanupExpired() {
        LocalDateTime threshold = LocalDateTime.now().minusDays(props.getMetering().getLogRetentionDays());
        int deleted = logMapper.delete(new LambdaQueryWrapper<GwRequestLogDO>().lt(GwRequestLogDO::getCreatedAt, threshold));
        if (deleted > 0) {
            ZoneLog.info("AggregationService", "cleanupExpired", "清理 {} 天前请求日志 {} 条", props.getMetering().getLogRetentionDays(), deleted);
        }
    }

    private long nullToZero(Integer v) {
        return v == null ? 0 : v;
    }

    private Integer mergeAvg(Integer currentAvg, int countAfterInc, int newValue) {
        if (countAfterInc <= 0 || currentAvg == null) {
            return newValue;
        }
        return (int) Math.round(((double) currentAvg * (countAfterInc - 1) + newValue) / countAfterInc);
    }
}

package com.zone.llmgateway.infrastructure.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.domain.gateway.PlatformAccessQuery;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwUsageStatDayMapper;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 聚合跑批：每日 00:05 以平台 access 流
 * （zone-log-platform ClickHouse，traceId 去重语义）为明细真源全量重算昨日聚合（幂等纠偏）。
 * 明细落库与清理已随 gw_request_log 退役（保留期归平台 TTL）；平台不可达时留痕跳过当日，
 * 实时 upsert（MeterCollector）不受影响。
 * <p>受 llm-gateway.platform.enabled 开关控制（批 1 解耦）：默认关——未接日志平台的部署
 * 不执行夜间重算、也不报错；打开（dev/test 及接平台的部署）才查询。</p>
 */
@Service
@RequiredArgsConstructor
public class AggregationService {

    private final PlatformAccessQuery platformAccessQuery;
    private final GwUsageStatDayMapper statMapper;
    private final ApiKeyRepository apiKeyRepository;
    private final GatewayProperties props;

    @Scheduled(cron = "0 5 0 * * ?", zone = "Asia/Shanghai")
    public void recomputeYesterdayAndCleanup() {
        if (!props.getPlatform().isEnabled()) {
            ZoneLog.info("AggregationService", "recomputeYesterdayAndCleanup",
                    "平台夜间重算未启用（llm-gateway.platform.enabled=false），跳过");
            return;
        }
        try {
            recompute(LocalDate.now().minusDays(1));
        } catch (Exception e) {
            ZoneLog.warn("AggregationService", "recomputeYesterdayAndCleanup",
                    "平台 access 查询失败，跳过当日纠偏（次日重算覆盖）: {}", e.toString());
        }
    }

    /**
     * 全量重算指定日的聚合（幂等：先删后插；数据源 = 平台 access 流聚合行）。
     */
    public void recompute(LocalDate date) {
        List<PlatformAccessQuery.AccessDailyRow> rows = platformAccessQuery.dailyAggregation(date);
        statMapper.delete(new LambdaQueryWrapper<GwUsageStatDayDO>().eq(GwUsageStatDayDO::getStatDate, date));
        // owner 回填按密钥现值（移交历史不可追溯，契约近似；重算与实时 upsert 同规则防漂移）
        List<Long> keyIds = rows.stream()
                .map(PlatformAccessQuery.AccessDailyRow::keyId)
                .filter(id -> id != null && id != UsageStatDay.UNATTRIBUTED)
                .distinct()
                .sorted()
                .toList();
        Map<Long, Long> owners = apiKeyRepository.findByIds(keyIds).stream()
                .collect(java.util.stream.Collectors.toMap(ApiKey::getId,
                        k -> k.getOwnerMemberId() == null ? UsageStatDay.UNATTRIBUTED : k.getOwnerMemberId(),
                        (a, b) -> a));
        for (PlatformAccessQuery.AccessDailyRow r : rows) {
            GwUsageStatDayDO row = new GwUsageStatDayDO();
            row.setStatDate(date);
            row.setAppId(r.appId());
            row.setAlias(r.alias());
            row.setChannelId(r.channelId());
            long keyId = r.keyId() == null ? UsageStatDay.UNATTRIBUTED : r.keyId();
            row.setKeyId(keyId);
            row.setOwnerMemberId(owners.getOrDefault(keyId, UsageStatDay.UNATTRIBUTED));
            row.setRequestCount((int) r.requestCount());
            row.setSuccessCount((int) r.successCount());
            row.setPromptTokens(r.promptTokens());
            row.setCompletionTokens(r.completionTokens());
            row.setTotalTokens(r.totalTokens());
            row.setCost(r.cost() == null ? BigDecimal.ZERO : r.cost());
            row.setTtftAvgMs(r.ttftAvgMs());
            row.setLatencyAvgMs(r.latencyAvgMs());
            statMapper.insert(row);
        }
        ZoneLog.info("AggregationService", "recompute", "聚合重算完成（数据源=平台 access 流）date={} rows={}",
                date, rows.size());
    }
}

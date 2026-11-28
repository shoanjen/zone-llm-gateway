package com.zone.llmgateway.infrastructure.meter;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.event.UsageRecorded;
import com.zone.llmgateway.domain.repository.MeteringRepository;
import com.zone.llmgateway.domain.service.MeterWindow;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRequestLogDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwRequestLogMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwUsageStatDayMapper;
import com.zone.middleware.log.ZoneLog;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 计量管道（FR-10/11 / design §7.5）：UsageRecorded → 有界队列（满则丢弃计数）→
 * 微批（batchSize 条或 1s）落 gw_request_log + 增量 UPSERT gw_usage_stat_day。
 * 虚拟线程消费，不阻塞请求关键路径。
 */
@Service
public class MeterCollector implements MeteringRepository {

    private final GwRequestLogMapper requestLogMapper;
    private final GwUsageStatDayMapper statMapper;
    private final GatewayProperties props;
    private final MeterWindow meterWindow;

    private final BlockingQueue<UsageRecorded> queue = new ArrayBlockingQueue<>(10_000);
    private volatile boolean running = true;
    private volatile long droppedCount = 0;

    public MeterCollector(GwRequestLogMapper requestLogMapper, GwUsageStatDayMapper statMapper,
                          GatewayProperties props, MeterWindow meterWindow) {
        this.requestLogMapper = requestLogMapper;
        this.statMapper = statMapper;
        this.props = props;
        this.meterWindow = meterWindow;
    }

    @EventListener
    public void onUsageRecorded(UsageRecorded event) {
        meterWindow.recordRequest(event.getHttpStatus() < 400);
        if (!queue.offer(event)) {
            droppedCount++;
            if (droppedCount % 100 == 1) {
                ZoneLog.warn("MeterCollector", "onUsageRecorded", "计量队列已满，累计丢弃 {} 条（见监控大盘）", droppedCount);
            }
        }
    }

    @PostConstruct
    public void start() {
        Thread.ofVirtual().name("meter-collector").start(this::drainLoop);
    }

    @PreDestroy
    public void stop() {
        running = false;
    }

    private void drainLoop() {
        List<UsageRecorded> batch = new ArrayList<>(props.getMetering().getBatchSize());
        while (running || !queue.isEmpty()) {
            try {
                UsageRecorded first = queue.poll(props.getMetering().getFlushIntervalMs(), TimeUnit.MILLISECONDS);
                if (first == null) {
                    continue;
                }
                batch.add(first);
                queue.drainTo(batch, props.getMetering().getBatchSize() - 1);
                flush(batch);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                ZoneLog.error("MeterCollector", "flush", "计量微批落库失败，丢弃 {} 条: {}", batch.size(), e.toString());
            } finally {
                batch.clear();
            }
        }
    }

    private void flush(List<UsageRecorded> events) {
        for (UsageRecorded ev : events) {
            GwRequestLogDO row = new GwRequestLogDO();
            row.setTraceId(ev.getTraceId());
            row.setAppId(ev.getAppId());
            row.setApiKeyId(ev.getApiKeyId());
            row.setClientIp(ev.getClientIp());
            row.setAlias(ev.getAlias());
            row.setRouteId(ev.getRouteId());
            row.setRouteSource(ev.getRouteSource());
            row.setChannelId(ev.getChannelId());
            row.setUpstreamModel(ev.getUpstreamModel());
            row.setHttpStatus(ev.getHttpStatus());
            row.setGwCode(ev.getGwCode());
            row.setPromptTokens(ev.getPromptTokens());
            row.setCompletionTokens(ev.getCompletionTokens());
            row.setTotalTokens(ev.getTotalTokens());
            row.setEstimated(ev.isEstimated() ? 1 : 0);
            row.setCost(ev.getCost());
            row.setTtftMs(ev.getTtftMs());
            row.setLatencyMs(ev.getLatencyMs());
            row.setRetried(ev.getRetried());
            row.setAttemptsJson(ev.getAttemptsJson());
            row.setSummary(ev.getSummary());
            row.setCreatedAt(ev.getCreatedAt());
            try {
                requestLogMapper.insert(row);
            } catch (Exception e) {
                ZoneLog.warn("MeterCollector", "flush", "请求日志插入失败 traceId={}: {}", ev.getTraceId(), e.toString());
                continue;
            }
            upsertStat(ev);
        }
    }

    /**
     * 增量日聚合（成本 = 事件时刻单价快照折算，模型改价不影响存量口径）。
     */
    private void upsertStat(UsageRecorded ev) {
        LocalDate today = LocalDate.now();
        BigDecimal cost = ev.getCost() == null ? BigDecimal.ZERO : ev.getCost();
        GwUsageStatDayDO existing = statMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<GwUsageStatDayDO>()
                .eq(GwUsageStatDayDO::getStatDate, today)
                .eq(GwUsageStatDayDO::getAppId, ev.getAppId())
                .eq(GwUsageStatDayDO::getAlias, ev.getAlias())
                .eq(GwUsageStatDayDO::getChannelId, ev.getChannelId()));
        if (existing == null) {
            GwUsageStatDayDO row = new GwUsageStatDayDO();
            row.setStatDate(today);
            row.setAppId(ev.getAppId());
            row.setAlias(ev.getAlias());
            row.setChannelId(ev.getChannelId());
            row.setRequestCount(1);
            row.setSuccessCount(ev.getHttpStatus() < 400 ? 1 : 0);
            row.setPromptTokens((long) ev.getPromptTokens());
            row.setCompletionTokens((long) ev.getCompletionTokens());
            row.setTotalTokens((long) ev.getTotalTokens());
            row.setCost(cost);
            row.setTtftAvgMs(ev.getTtftMs());
            row.setLatencyAvgMs(ev.getLatencyMs());
            try {
                statMapper.insert(row);
            } catch (Exception dup) {
                updateExisting(ev, cost); // 并发首插唯一键冲突 → 转更新
            }
        } else {
            updateExistingRow(existing, ev, cost);
        }
    }

    private void updateExisting(UsageRecorded ev, BigDecimal cost) {
        GwUsageStatDayDO existing = statMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<GwUsageStatDayDO>()
                .eq(GwUsageStatDayDO::getStatDate, LocalDate.now())
                .eq(GwUsageStatDayDO::getAppId, ev.getAppId())
                .eq(GwUsageStatDayDO::getAlias, ev.getAlias())
                .eq(GwUsageStatDayDO::getChannelId, ev.getChannelId()));
        if (existing != null) {
            updateExistingRow(existing, ev, cost);
        }
    }

    private void updateExistingRow(GwUsageStatDayDO row, UsageRecorded ev, BigDecimal cost) {
        row.setRequestCount(row.getRequestCount() + 1);
        row.setSuccessCount(row.getSuccessCount() + (ev.getHttpStatus() < 400 ? 1 : 0));
        row.setPromptTokens(row.getPromptTokens() + ev.getPromptTokens());
        row.setCompletionTokens(row.getCompletionTokens() + ev.getCompletionTokens());
        row.setTotalTokens(row.getTotalTokens() + ev.getTotalTokens());
        row.setCost(row.getCost().add(cost));
        if (ev.getTtftMs() != null) {
            row.setTtftAvgMs(avg(row.getTtftAvgMs(), row.getSuccessCount(), ev.getTtftMs()));
        }
        row.setLatencyAvgMs(avg(row.getLatencyAvgMs(), row.getRequestCount(), ev.getLatencyMs()));
        statMapper.updateById(row);
    }

    private Integer avg(Integer currentAvg, int countAfterInc, int newValue) {
        if (countAfterInc <= 0 || currentAvg == null) {
            return newValue;
        }
        return (int) Math.round(((double) currentAvg * (countAfterInc - 1) + newValue) / countAfterInc);
    }

    @Override
    public long droppedCount() {
        return droppedCount;
    }
}

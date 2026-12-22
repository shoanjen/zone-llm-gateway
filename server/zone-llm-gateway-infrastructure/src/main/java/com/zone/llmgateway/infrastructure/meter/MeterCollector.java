package com.zone.llmgateway.infrastructure.meter;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.domain.event.UsageRecorded;
import com.zone.llmgateway.domain.repository.MeteringRepository;
import com.zone.llmgateway.domain.service.MeterWindow;
import com.zone.llmgateway.infrastructure.log.StructuredLogEmitter;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwUsageStatDayMapper;
import com.zone.middleware.log.ZoneLog;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * 计量管道：UsageRecorded → 计费行队列（满则丢弃计数）/ 失败访问行独立队列（满则丢弃计数，另有每秒发射上限）→
 * 微批发射 access JSON 行（平台 access 流）+ 增量 UPSERT gw_usage_stat_day。
 * 两类行分队列、分微批：失败洪峰占满自己的队列，挤不掉计费行。虚拟线程消费，不阻塞请求关键路径。
 */
@Service
public class MeterCollector implements MeteringRepository {

    /**
     * 计费行队列容量
     */
    private static final int BILLABLE_QUEUE_CAPACITY = 10_000;
    /**
     * 失败访问行队列容量
     */
    private static final int FAILURE_QUEUE_CAPACITY = 2_000;
    /**
     * 每轮处理的失败行上限
     */
    private static final int FAILURE_BATCH_MAX = 500;
    /**
     * 「无渠道」在统计表里的取值（失败行没有渠道）；唯一键 (stat_date, app_id, alias, channel_id) 的去重靠它才生效
     */
    private static final long NO_CHANNEL_ID = 0L;

    private final StructuredLogEmitter emitter;
    private final GwUsageStatDayMapper statMapper;
    private final GatewayProperties props;
    private final MeterWindow meterWindow;
    /** 批 3a US5：公开别名集（快照 5s 缓存读）；缺省 null=保守折叠仅 model_not_found */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.zone.llmgateway.domain.repository.GatewayConfigRepository configRepository;
    private volatile java.util.Collection<String> knownAliases;
    private final LongSupplier clockMillis;

    private final BlockingQueue<UsageRecorded> queue = new ArrayBlockingQueue<>(BILLABLE_QUEUE_CAPACITY);
    private final BlockingQueue<UsageRecorded> failureQueue = new ArrayBlockingQueue<>(FAILURE_QUEUE_CAPACITY);
    private volatile boolean running = true;
    private final AtomicLong droppedCount = new AtomicLong();
    private final AtomicLong droppedFailureCount = new AtomicLong();
    private final AtomicLong suppressedFailureCount = new AtomicLong();
    /**
     * 失败行限速的固定窗口（秒）与窗口内已放行条数；只在计量线程读写
     */
    private long permitWindowSec = -1;
    private int permitsUsed;

    @Autowired
    public MeterCollector(StructuredLogEmitter emitter, GwUsageStatDayMapper statMapper,
                          GatewayProperties props, MeterWindow meterWindow) {
        this(emitter, statMapper, props, meterWindow, System::currentTimeMillis);
    }

    MeterCollector(StructuredLogEmitter emitter, GwUsageStatDayMapper statMapper,
                   GatewayProperties props, MeterWindow meterWindow, LongSupplier clockMillis) {
        this.emitter = emitter;
        this.statMapper = statMapper;
        this.props = props;
        this.meterWindow = meterWindow;
        this.clockMillis = clockMillis;
    }

    @EventListener
    public void onUsageRecorded(UsageRecorded event) {
        meterWindow.recordRequest(event.getHttpStatus() < 400);
        if (event.getHttpStatus() >= 400) {
            if (!failureQueue.offer(event)) {
                warnOnDrop(droppedFailureCount, "失败访问行队列已满");
            }
            return;
        }
        if (!queue.offer(event)) {
            warnOnDrop(droppedCount, "计量队列已满");
        }
    }

    private void warnOnDrop(AtomicLong counter, String what) {
        long dropped = counter.incrementAndGet();
        if (dropped % 100 == 1) {
            ZoneLog.warn("MeterCollector", "onUsageRecorded", "{}，累计丢弃 {} 条（见监控大盘）", what, dropped);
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

    /**
     * 每轮先清一批计费行，再处理一批失败行；停止后两个队列都清空才退出。
     */
    private void drainLoop() {
        List<UsageRecorded> batch = new ArrayList<>(props.getMetering().getBatchSize());
        List<UsageRecorded> failures = new ArrayList<>(FAILURE_BATCH_MAX);
        while (running || !queue.isEmpty() || !failureQueue.isEmpty()) {
            try {
                // 停机后不再等待：把剩余行排空即退出
                UsageRecorded first = running
                        ? queue.poll(props.getMetering().getFlushIntervalMs(), TimeUnit.MILLISECONDS)
                        : queue.poll();
                if (first != null) {
                    batch.add(first);
                    queue.drainTo(batch, props.getMetering().getBatchSize() - 1);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            try {
                flush(batch);
            } catch (Exception e) {
                ZoneLog.error("MeterCollector", "flush", "计量微批落库失败，丢弃 {} 条: {}", batch.size(), e.toString());
            } finally {
                batch.clear();
            }
            try {
                failureQueue.drainTo(failures, FAILURE_BATCH_MAX);
                flushFailures(failures);
            } catch (Exception e) {
                ZoneLog.error("MeterCollector", "flushFailures", "失败访问行微批发射失败，丢弃 {} 条: {}",
                        failures.size(), e.toString());
            } finally {
                failures.clear();
            }
        }
    }

    private void flush(List<UsageRecorded> events) {
        refreshKnownAliases();
        for (UsageRecorded ev : events) {
            emitter.emitAccess(ev);
            upsertStat(ev);
        }
    }

    /**
     * 失败访问行：受每秒上限约束；发射访问行，有应用的才累加统计。
     */
    private void flushFailures(List<UsageRecorded> events) {
        refreshKnownAliases();
        for (UsageRecorded ev : events) {
            if (!tryAcquireFailurePermit()) {
                suppressedFailureCount.incrementAndGet();
                continue;
            }
            emitter.emitAccess(ev);
            upsertStat(ev);
        }
    }

    /**
     * 失败行每秒许可：固定窗口，不跨秒累积；只在计量线程调用。
     */
    /** 每微批刷一次公开别名集（配置快照缓存，异常保留旧值）。 */
    private void refreshKnownAliases() {
        if (configRepository == null) {
            return;
        }
        try {
            var snap = configRepository.snapshot();
            if (snap != null) {
                knownAliases = java.util.Set.copyOf(snap.routesByAlias().keySet());
            }
        } catch (Exception ignore) {
            // 观测失败保留旧集
        }
    }

    private boolean tryAcquireFailurePermit() {
        long sec = clockMillis.getAsLong() / 1000;
        if (sec != permitWindowSec) {
            permitWindowSec = sec;
            permitsUsed = 0;
        }
        if (permitsUsed >= props.getMetering().getRejectLinesPerSecond()) {
            return false;
        }
        permitsUsed++;
        return true;
    }

    /**
     * 增量日聚合（成本 = 事件时刻单价快照折算，模型改价不影响存量口径）。
     * 没有应用（认证失败）只发访问行不入统计；没有渠道记 0。
     */
    private void upsertStat(UsageRecorded ev) {
        if (ev.getAppId() == null) {
            return;
        }
        long channelId = ev.getChannelId() == null ? NO_CHANNEL_ID : ev.getChannelId();
        // 批 3a 归因（D1）：无密钥/无归属事件归一未归因桶 0；查重键面含 key_id（同应用同别名不同密钥不互并）
        long keyId = ev.getApiKeyId() == null ? UsageStatDay.UNATTRIBUTED : ev.getApiKeyId();
        // 批 3a US5/D7：未知模型别名归一保留桶（访问行保留原别名，仅统计侧折叠）
        String statAlias = UsageStatDay.foldAlias(ev.getGwCode(), ev.getAlias(), knownAliases);
        long ownerMemberId = ev.getOwnerMemberId() == null ? UsageStatDay.UNATTRIBUTED : ev.getOwnerMemberId();
        LocalDate today = LocalDate.now();
        BigDecimal cost = ev.getCost() == null ? BigDecimal.ZERO : ev.getCost();
        GwUsageStatDayDO existing = statMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<GwUsageStatDayDO>()
                .eq(GwUsageStatDayDO::getStatDate, today)
                .eq(GwUsageStatDayDO::getAppId, ev.getAppId())
                .eq(GwUsageStatDayDO::getAlias, statAlias)
                .eq(GwUsageStatDayDO::getChannelId, channelId)
                .eq(GwUsageStatDayDO::getKeyId, keyId));
        if (existing == null) {
            GwUsageStatDayDO row = new GwUsageStatDayDO();
            row.setStatDate(today);
            row.setAppId(ev.getAppId());
            row.setAlias(statAlias);
            row.setChannelId(channelId);
            row.setKeyId(keyId);
            row.setOwnerMemberId(ownerMemberId);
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
                updateExisting(ev, cost, channelId, keyId, statAlias); // 并发首插唯一键冲突 → 转更新
            }
        } else {
            updateExistingRow(existing, ev, cost);
        }
    }

    private void updateExisting(UsageRecorded ev, BigDecimal cost, long channelId, long keyId, String statAlias) {
        GwUsageStatDayDO existing = statMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<GwUsageStatDayDO>()
                .eq(GwUsageStatDayDO::getStatDate, LocalDate.now())
                .eq(GwUsageStatDayDO::getAppId, ev.getAppId())
                .eq(GwUsageStatDayDO::getAlias, statAlias)
                .eq(GwUsageStatDayDO::getChannelId, channelId)
                .eq(GwUsageStatDayDO::getKeyId, keyId));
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
        return droppedCount.get();
    }

    @Override
    public long droppedFailureCount() {
        return droppedFailureCount.get();
    }

    @Override
    public long suppressedFailureCount() {
        return suppressedFailureCount.get();
    }
}

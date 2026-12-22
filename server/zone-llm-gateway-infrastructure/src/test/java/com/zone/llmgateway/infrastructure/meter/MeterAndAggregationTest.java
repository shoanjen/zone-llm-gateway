package com.zone.llmgateway.infrastructure.meter;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.event.UsageRecorded;
import com.zone.llmgateway.domain.gateway.PlatformAccessQuery;
import com.zone.llmgateway.domain.service.MeterWindow;
import com.zone.llmgateway.infrastructure.job.AggregationService;
import com.zone.llmgateway.infrastructure.log.StructuredLogEmitter;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwUsageStatDayMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 计量管道与聚合跑批（access 行发射 + stat upsert；
 * 重算数据源=平台 access 流防腐接口）。
 */
class MeterAndAggregationTest {

    private UsageRecorded event(int status, long cost) {
        return UsageRecorded.builder()
                .traceId("01T").appId(1L).alias("test-alias").channelId(1L).upstreamModel("m")
                .httpStatus(status).promptTokens(9).completionTokens(3).totalTokens(12)
                .ttftMs(50).latencyMs(120).retried(0)
                .attemptsJson("[{\"channel\":\"mock-01\",\"code\":\"ok\",\"costMs\":5}]")
                .summary("hi").cost(BigDecimal.valueOf(cost)).createdAt(LocalDateTime.now())
                .build();
    }

    @Test
    void collector_flush_shouldEmitAccessAndUpsertStat() {
        StructuredLogEmitter emitter = mock(StructuredLogEmitter.class);
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        MeterCollector collector = new MeterCollector(emitter, statMapper, new GatewayProperties(), new MeterWindow());
        when(statMapper.selectOne(any())).thenReturn(null);

        List<UsageRecorded> batch = List.of(event(200, 1), event(502, 0));
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(collector, "flush", batch);

        verify(emitter, times(2)).emitAccess(any()); // 每条事件一条 access 行（成功与失败都发）
        ArgumentCaptor<GwUsageStatDayDO> cap = ArgumentCaptor.forClass(GwUsageStatDayDO.class);
        verify(statMapper, Mockito.times(2)).insert(cap.capture()); // 每条事件首插一行（selectOne 均 null）
        GwUsageStatDayDO first = cap.getAllValues().get(0);
        assertEquals(1, first.getRequestCount());
        assertEquals(1, first.getSuccessCount());
        assertEquals(12, first.getTotalTokens());
        assertEquals(0, first.getCost().compareTo(BigDecimal.ONE));
    }

    @Test
    void collector_fullQueue_shouldDropNotBlock() {
        MeterCollector collector = new MeterCollector(
                mock(StructuredLogEmitter.class), mock(GwUsageStatDayMapper.class), new GatewayProperties(), new MeterWindow());
        // 队列容量 10k；灌入 10_005 条应全部返回（丢弃计数>0），不阻塞
        for (int i = 0; i < 10_005; i++) {
            collector.onUsageRecorded(event(200, 0));
        }
        assertTrue(collector.droppedCount() >= 5);
    }

    @Test
    void aggregation_recompute_shouldGroupFromPlatformRows() {
        PlatformAccessQuery platform = mock(PlatformAccessQuery.class);
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        GatewayProperties enabled = new GatewayProperties();
        enabled.getPlatform().setEnabled(true);
        com.zone.llmgateway.domain.repository.ApiKeyRepository apiKeys = mock(com.zone.llmgateway.domain.repository.ApiKeyRepository.class);
        com.zone.llmgateway.domain.entity.ApiKey k9 = new com.zone.llmgateway.domain.entity.ApiKey();
        k9.setId(9L);
        k9.setOwnerMemberId(7L);
        when(apiKeys.findByIds(List.of(9L))).thenReturn(List.of(k9));
        AggregationService svc = new AggregationService(platform, statMapper, apiKeys, enabled);

        when(platform.dailyAggregation(LocalDate.of(2026, 11, 13))).thenReturn(List.of(
                new PlatformAccessQuery.AccessDailyRow(1L, "glm-4-flash", 1L, 9L,
                        2, 1, 13, 5, 18, BigDecimal.valueOf(0.5), 40, 75)));

        svc.recompute(LocalDate.of(2026, 11, 13));

        ArgumentCaptor<GwUsageStatDayDO> cap = ArgumentCaptor.forClass(GwUsageStatDayDO.class);
        verify(statMapper).delete(any());
        GwUsageStatDayDO written = cap.getAllValues().isEmpty() ? captureInsert(statMapper, cap) : cap.getValue();
        assertEquals(9L, written.getKeyId(), "重算行必须带归因密钥（D1 防重算覆盖打回未归因）");
        assertEquals(7L, written.getOwnerMemberId(), "owner 按密钥现值回填（近似语义已登记契约）");
        assertEquals(2, written.getRequestCount());
        assertEquals(1, cap.getValue().getSuccessCount());
        assertEquals(18, cap.getValue().getTotalTokens());
        assertEquals(0, cap.getValue().getCost().compareTo(BigDecimal.valueOf(0.5)));
        assertEquals(75, cap.getValue().getLatencyAvgMs());
    }

    @Test
    void aggregation_platformDown_shouldThrowForScheduledSkip() {
        PlatformAccessQuery platform = mock(PlatformAccessQuery.class);
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        GatewayProperties enabled = new GatewayProperties();
        enabled.getPlatform().setEnabled(true);
        AggregationService svc = new AggregationService(platform, statMapper,
                mock(com.zone.llmgateway.domain.repository.ApiKeyRepository.class), enabled);
        when(platform.dailyAggregation(any())).thenThrow(
                new com.zone.middleware.common.exception.ZoneBusinessException(
                        com.zone.middleware.common.error.BusinessError.BUSINESS_FAILED, "平台 access 查询失败: timeout"));
        // recompute 抛定码异常 → 调度入口捕获留痕跳过当日（实时 upsert 不受影响）
        assertThrows(com.zone.middleware.common.exception.ZoneBusinessException.class,
                () -> svc.recompute(LocalDate.of(2026, 11, 13)));
        verify(statMapper, never()).delete(any());
    }

    private static GwUsageStatDayDO captureInsert(GwUsageStatDayMapper mapper, ArgumentCaptor<GwUsageStatDayDO> cap) {
        Mockito.verify(mapper).insert(cap.capture());
        return cap.getValue();
    }

    // ===== 失败访问行：独立队列 + 每秒上限；统计表「无渠道」记 0、无应用不入统计 =====

    /**
     * 可控时钟（失败行限速窗口由测试推进，不依赖真实时间）。
     */
    private final AtomicLong now = new AtomicLong(1_700_000_000_000L);

    private MeterCollector startedCollector(GatewayProperties props, StructuredLogEmitter emitter,
                                            GwUsageStatDayMapper statMapper) {
        MeterCollector collector = new MeterCollector(emitter, statMapper, props, new MeterWindow(), now::get);
        collector.start();
        return collector;
    }

    /**
     * 失败行事件：alias 为 64 个字符、channelId 可为 null（无渠道）、token 三项为 0。
     */
    private UsageRecorded event(int status, Long channelId) {
        return UsageRecorded.builder()
                .traceId("01T").appId(1L).alias("x".repeat(64)).channelId(channelId)
                .httpStatus(status).promptTokens(0).completionTokens(0).totalTokens(0)
                .latencyMs(10).retried(0).attemptsJson("[]")
                .cost(BigDecimal.ZERO).createdAt(LocalDateTime.now())
                .build();
    }

    private static void await(String what, java.util.function.BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5_000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("等待超时: " + what);
            }
            Thread.sleep(10);
        }
    }

    @Test
    void collector_failureLine_shouldEmitAndCountAsFailureWithChannelZero() {
        StructuredLogEmitter emitter = mock(StructuredLogEmitter.class);
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        when(statMapper.selectOne(any())).thenReturn(null);
        MeterCollector collector = startedCollector(new GatewayProperties(), emitter, statMapper);
        try {
            collector.onUsageRecorded(event(502, null));
            ArgumentCaptor<GwUsageStatDayDO> cap = ArgumentCaptor.forClass(GwUsageStatDayDO.class);
            verify(statMapper, timeout(3000)).insert(cap.capture());
            assertEquals(0L, cap.getValue().getChannelId());
            assertEquals(64, cap.getValue().getAlias().length());
            assertEquals(1, cap.getValue().getRequestCount());
            assertEquals(0, cap.getValue().getSuccessCount());
            verify(emitter, timeout(3000)).emitAccess(any());
        } finally {
            collector.stop();
        }
    }

    @Test
    void collector_failureFlood_shouldNotDropBillableLines() throws Exception {
        GatewayProperties props = new GatewayProperties();
        props.getMetering().setRejectLinesPerSecond(50);
        StructuredLogEmitter emitter = mock(StructuredLogEmitter.class);
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        when(statMapper.selectOne(any())).thenReturn(null);
        MeterCollector collector = startedCollector(props, emitter, statMapper);
        try {
            for (int i = 0; i < 3_000; i++) {
                collector.onUsageRecorded(event(429, 1L));
            }
            for (int i = 0; i < 20; i++) {
                collector.onUsageRecorded(event(200, 1L));
            }
            ArgumentCaptor<UsageRecorded> cap = ArgumentCaptor.forClass(UsageRecorded.class);
            // 时钟冻结：失败行只有当前窗口的 50 条额度，加 20 条计费行 = 恰好 70 条发射
            verify(emitter, timeout(5000).times(70)).emitAccess(cap.capture());
            long failures = cap.getAllValues().stream().filter(e -> e.getHttpStatus() >= 400).count();
            assertEquals(20, cap.getAllValues().size() - failures, "计费行一条不少");
            assertEquals(50, failures, "失败行不超过每秒上限");
            // 每条失败行恰好落入 丢弃 / 抑制 / 发射 三者之一
            await("失败行处置完毕", () -> collector.droppedFailureCount() + collector.suppressedFailureCount() == 2_950);
            assertEquals(1_000, collector.droppedFailureCount());
            assertEquals(0, collector.droppedCount());
        } finally {
            collector.stop();
        }
    }

    @Test
    void collector_failureLineCap_shouldResetNextSecond() throws Exception {
        GatewayProperties props = new GatewayProperties();
        props.getMetering().setRejectLinesPerSecond(2);
        StructuredLogEmitter emitter = mock(StructuredLogEmitter.class);
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        when(statMapper.selectOne(any())).thenReturn(null);
        MeterCollector collector = startedCollector(props, emitter, statMapper);
        try {
            for (int i = 0; i < 5; i++) {
                collector.onUsageRecorded(event(429, 1L));
            }
            ArgumentCaptor<UsageRecorded> cap = ArgumentCaptor.forClass(UsageRecorded.class);
            verify(emitter, timeout(3000).times(2)).emitAccess(cap.capture());
            await("窗口内超限行抑制完毕", () -> collector.suppressedFailureCount() == 3);
            now.addAndGet(1_000);
            collector.onUsageRecorded(event(429, 1L));
            verify(emitter, timeout(3000).times(3)).emitAccess(cap.capture());
        } finally {
            collector.stop();
        }
    }

    @Test
    void collector_repeatedFailures_shouldAccumulateOnOneStatRow() {
        StructuredLogEmitter emitter = mock(StructuredLogEmitter.class);
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        GwUsageStatDayDO existing = new GwUsageStatDayDO();
        existing.setRequestCount(3);
        existing.setSuccessCount(3);
        existing.setChannelId(0L);
        existing.setCost(java.math.BigDecimal.ZERO);
        existing.setPromptTokens(0L);
        existing.setCompletionTokens(0L);
        existing.setTotalTokens(0L);
        when(statMapper.selectOne(any())).thenReturn(existing);
        MeterCollector collector = startedCollector(new GatewayProperties(), emitter, statMapper);
        try {
            collector.onUsageRecorded(event(429, null));
            ArgumentCaptor<GwUsageStatDayDO> cap = ArgumentCaptor.forClass(GwUsageStatDayDO.class);
            verify(statMapper, timeout(3000)).updateById(cap.capture());
            assertEquals(4, cap.getValue().getRequestCount());
            assertEquals(3, cap.getValue().getSuccessCount());
            assertEquals(0L, cap.getValue().getChannelId());
            verify(statMapper, never()).insert(any(GwUsageStatDayDO.class));
        } finally {
            collector.stop();
        }
    }

    @Test
    void collector_failureWithoutApp_shouldEmitWithoutStat() {
        StructuredLogEmitter emitter = mock(StructuredLogEmitter.class);
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        MeterCollector collector = startedCollector(new GatewayProperties(), emitter, statMapper);
        try {
            // 认证失败：没有应用，只发访问行
            collector.onUsageRecorded(UsageRecorded.builder()
                    .traceId("01AUTH").path("/v1/chat/completions").clientIp("10.0.0.9").alias("glm-4-flash")
                    .httpStatus(401).gwCode("invalid_api_key").attemptsJson("[]").callMode("stream")
                    .cost(BigDecimal.ZERO).createdAt(LocalDateTime.now())
                    .build());
            verify(emitter, timeout(3000)).emitAccess(any());
            verify(statMapper, after(300).never()).selectOne(any());
            verify(statMapper, never()).insert(any(GwUsageStatDayDO.class));
            verify(statMapper, never()).updateById(any(GwUsageStatDayDO.class));
        } finally {
            collector.stop();
        }
    }
}

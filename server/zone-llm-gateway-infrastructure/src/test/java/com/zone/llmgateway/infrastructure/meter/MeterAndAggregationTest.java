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
        AggregationService svc = new AggregationService(platform, statMapper);

        when(platform.dailyAggregation(LocalDate.of(2026, 11, 13))).thenReturn(List.of(
                new PlatformAccessQuery.AccessDailyRow(1L, "glm-4-flash", 1L,
                        2, 1, 13, 5, 18, BigDecimal.valueOf(0.5), 40, 75)));

        svc.recompute(LocalDate.of(2026, 11, 13));

        ArgumentCaptor<GwUsageStatDayDO> cap = ArgumentCaptor.forClass(GwUsageStatDayDO.class);
        verify(statMapper).delete(any());
        verify(statMapper).insert(cap.capture());
        assertEquals(2, cap.getValue().getRequestCount());
        assertEquals(1, cap.getValue().getSuccessCount());
        assertEquals(18, cap.getValue().getTotalTokens());
        assertEquals(0, cap.getValue().getCost().compareTo(BigDecimal.valueOf(0.5)));
        assertEquals(75, cap.getValue().getLatencyAvgMs());
    }

    @Test
    void aggregation_platformDown_shouldThrowForScheduledSkip() {
        PlatformAccessQuery platform = mock(PlatformAccessQuery.class);
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        AggregationService svc = new AggregationService(platform, statMapper);
        when(platform.dailyAggregation(any())).thenThrow(
                new com.zone.middleware.common.exception.ZoneBusinessException(
                        com.zone.middleware.common.error.BusinessError.BUSINESS_FAILED, "平台 access 查询失败: timeout"));
        // recompute 抛定码异常 → 调度入口捕获留痕跳过当日（实时 upsert 不受影响）
        assertThrows(com.zone.middleware.common.exception.ZoneBusinessException.class,
                () -> svc.recompute(LocalDate.of(2026, 11, 13)));
        verify(statMapper, never()).delete(any());
    }
}

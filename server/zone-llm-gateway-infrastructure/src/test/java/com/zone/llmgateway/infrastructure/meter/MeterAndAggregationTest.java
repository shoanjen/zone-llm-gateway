package com.zone.llmgateway.infrastructure.meter;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.event.UsageRecorded;
import com.zone.llmgateway.domain.service.MeterWindow;
import com.zone.llmgateway.infrastructure.job.AggregationService;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRequestLogDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwRequestLogMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwUsageStatDayMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 计量管道与聚合跑批（spec usage-governance R5/R7 单元面）。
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
    void collector_flush_shouldInsertLogAndUpsertStat() {
        GwRequestLogMapper logMapper = mock(GwRequestLogMapper.class);
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        MeterCollector collector = new MeterCollector(logMapper, statMapper, new GatewayProperties(), new MeterWindow());
        Mockito.doAnswer(inv -> {
            GwRequestLogDO row = inv.getArgument(0);
            row.setId(1L);
            return 1;
        }).when(logMapper).insert(any(GwRequestLogDO.class));
        when(statMapper.selectOne(any())).thenReturn(null);

        List<UsageRecorded> batch = List.of(event(200, 1), event(502, 0));
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(collector, "flush", batch);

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
                mock(GwRequestLogMapper.class), mock(GwUsageStatDayMapper.class), new GatewayProperties(), new MeterWindow());
        // 队列容量 10k；灌入 10_005 条应全部返回（丢弃计数>0），不阻塞
        for (int i = 0; i < 10_005; i++) {
            collector.onUsageRecorded(event(200, 0));
        }
        assertTrue(collector.droppedCount() >= 5);
    }

    @Test
    void aggregation_recompute_shouldGroupByAppAliasChannel() {
        GwRequestLogMapper logMapper = mock(GwRequestLogMapper.class);
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        AggregationService svc = new AggregationService(logMapper, statMapper, new GatewayProperties());

        GwRequestLogDO a = new GwRequestLogDO();
        a.setAppId(1L);
        a.setAlias("glm-4-flash");
        a.setChannelId(1L);
        a.setHttpStatus(200);
        a.setPromptTokens(10);
        a.setCompletionTokens(5);
        a.setTotalTokens(15);
        a.setCost(BigDecimal.valueOf(0.5));
        a.setLatencyMs(100);
        a.setTtftMs(40);
        GwRequestLogDO b = new GwRequestLogDO();
        b.setAppId(1L);
        b.setAlias("glm-4-flash");
        b.setChannelId(1L);
        b.setHttpStatus(502);
        b.setPromptTokens(3);
        b.setCompletionTokens(0);
        b.setTotalTokens(3);
        b.setCost(BigDecimal.ZERO);
        b.setLatencyMs(50);
        when(logMapper.selectList(any())).thenReturn(List.of(a, b));

        svc.recompute(java.time.LocalDate.of(2026, 11, 13));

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
    void aggregation_cleanup_shouldDeleteOldLogs() {
        GwRequestLogMapper logMapper = mock(GwRequestLogMapper.class);
        AggregationService svc = new AggregationService(logMapper, mock(GwUsageStatDayMapper.class), new GatewayProperties());
        when(logMapper.delete(any())).thenReturn(7);
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(svc, "cleanupExpired");
        verify(logMapper, atLeastOnce()).delete(any());
    }
}

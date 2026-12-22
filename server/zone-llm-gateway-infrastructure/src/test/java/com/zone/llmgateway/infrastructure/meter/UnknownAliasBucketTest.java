package com.zone.llmgateway.infrastructure.meter;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.domain.event.UsageRecorded;
import com.zone.llmgateway.domain.service.MeterWindow;
import com.zone.llmgateway.infrastructure.log.StructuredLogEmitter;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwUsageStatDayMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 3a US5（批 0 遗留②）：model_not_found 失败行别名归一保留桶 _unknown（统计行零增殖），
 * 访问行原别名不受影响（平台侧可查由 emitAccess 保障，本测断统计侧）。
 */
class UnknownAliasBucketTest {

    private UsageRecorded ev(String gwCode, String alias) {
        return UsageRecorded.builder()
                .traceId("01T").path("/v1/chat/completions").appId(1L).apiKeyId(9L).ownerMemberId(7L)
                .alias(alias).httpStatus(404).gwCode(gwCode)
                .promptTokens(0).completionTokens(0).totalTokens(0).latencyMs(5).retried(0)
                .attemptsJson("[]").callMode("sync").cost(BigDecimal.ZERO).createdAt(LocalDateTime.now())
                .build();
    }

    private String statAliasOf(UsageRecorded event) {
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        when(statMapper.selectOne(any())).thenReturn(null);
        MeterCollector collector = new MeterCollector(mock(StructuredLogEmitter.class), statMapper,
                new GatewayProperties(), new MeterWindow());
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(collector, "flush", List.of(event));
        ArgumentCaptor<GwUsageStatDayDO> cap = ArgumentCaptor.forClass(GwUsageStatDayDO.class);
        verify(statMapper).insert(cap.capture());
        return cap.getValue().getAlias();
    }

    @Test
    void modelNotFound_shouldNormalizeToReservedBucket() {
        assertEquals(UsageStatDay.UNKNOWN_ALIAS, statAliasOf(ev("model_not_found", "zzz-" + System.nanoTime())));
    }

    @Test
    void governanceRejection_withKnownAlias_keepsOriginalAlias() {
        // quota_exceeded 是路由/治理拒绝（无渠道），但别名在公开别名集内 → 保留自身行（治理可见性）
        assertEquals("glm-4.1", statAliasOfWith("quota_exceeded", "glm-4.1", true));
    }

    @Test
    void governanceRejection_withUnknownAlias_foldsToBucket() {
        // FR-016：429/403 治理拒绝同样可被随机别名刷行——别名不在公开集内必须折叠
        assertEquals(UsageStatDay.UNKNOWN_ALIAS, statAliasOfWith("rate_limit_exceeded", "zzz-random", true));
    }

    @Test
    void snapshotUnavailable_foldsOnlyModelNotFound() {
        // 保守降级：配置快照缺席时治理拒绝行保留原别名（不打误折叠）
        assertEquals("glm-4.1", statAliasOf(ev("quota_exceeded", "glm-4.1")));
    }

    private String statAliasOfWith(String gwCode, String alias, boolean withConfig) {
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        when(statMapper.selectOne(any())).thenReturn(null);
        MeterCollector collector = new MeterCollector(mock(StructuredLogEmitter.class), statMapper,
                new GatewayProperties(), new MeterWindow());
        if (withConfig) {
            com.zone.llmgateway.domain.repository.GatewayConfigRepository cfg =
                    mock(com.zone.llmgateway.domain.repository.GatewayConfigRepository.class);
            when(cfg.snapshot()).thenReturn(new com.zone.llmgateway.domain.valueobject.ConfigSnapshot(
                    java.util.Map.of(), java.util.Map.of(), java.util.Map.of("glm-4.1", mock(com.zone.llmgateway.domain.valueobject.RouteView.class)),
                    java.util.Map.of(), java.util.Map.of(), java.util.Map.of(), java.util.List.of()));
            org.springframework.test.util.ReflectionTestUtils.setField(collector, "configRepository", cfg);
        }
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(collector, "flush",
                java.util.List.of(ev(gwCode, alias)));
        ArgumentCaptor<GwUsageStatDayDO> cap = ArgumentCaptor.forClass(GwUsageStatDayDO.class);
        verify(statMapper).insert(cap.capture());
        return cap.getValue().getAlias();
    }
}

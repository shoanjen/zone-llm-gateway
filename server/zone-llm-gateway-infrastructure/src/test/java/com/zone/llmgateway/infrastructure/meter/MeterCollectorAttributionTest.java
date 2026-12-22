package com.zone.llmgateway.infrastructure.meter;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.domain.event.UsageRecorded;
import com.zone.llmgateway.domain.service.MeterWindow;
import com.zone.llmgateway.infrastructure.log.StructuredLogEmitter;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwUsageStatDayMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 3a US1 归因入行（D1）：日聚合行携带 key_id/owner_member_id 快照；
 * 无密钥事件归一未归因桶（0）；upsert 查重键面含 key_id（同密钥不同把不互并）。
 */
class MeterCollectorAttributionTest {

    @BeforeAll
    static void warmTableInfo() {
        // 纯单测里 Wrapper 列名解析需 TableInfo 预热（MyBatis-Plus 3.5.12 已知坑）
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), GwUsageStatDayDO.class);
    }

    private UsageRecorded event(Long keyId, Long ownerMemberId) {
        return UsageRecorded.builder()
                .traceId("01T").path("/v1/chat/completions").appId(1L).apiKeyId(keyId).ownerMemberId(ownerMemberId)
                .alias("glm-4.1").channelId(3L).httpStatus(200).gwCode("ok")
                .promptTokens(10).completionTokens(2).totalTokens(12)
                .latencyMs(100).retried(0).attemptsJson("[]").callMode("sync")
                .cost(new BigDecimal("0.5")).createdAt(LocalDateTime.now())
                .build();
    }

    private void flush(UsageRecorded ev, GwUsageStatDayMapper statMapper) {
        MeterCollector collector = new MeterCollector(mock(StructuredLogEmitter.class), statMapper,
                new GatewayProperties(), new MeterWindow());
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(collector, "flush", List.of(ev));
    }

    @Test
    void successEvent_shouldWriteAttributionColumns() {
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        when(statMapper.selectOne(any())).thenReturn(null);
        flush(event(9L, 7L), statMapper);
        ArgumentCaptor<GwUsageStatDayDO> cap = ArgumentCaptor.forClass(GwUsageStatDayDO.class);
        verify(statMapper).insert(cap.capture());
        assertEquals(9L, cap.getValue().getKeyId());
        assertEquals(7L, cap.getValue().getOwnerMemberId());
    }

    @Test
    void unattributedEvent_shouldNormalizeZeroBucket() {
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        when(statMapper.selectOne(any())).thenReturn(null);
        flush(event(null, null), statMapper);
        ArgumentCaptor<GwUsageStatDayDO> cap = ArgumentCaptor.forClass(GwUsageStatDayDO.class);
        verify(statMapper).insert(cap.capture());
        assertEquals(UsageStatDay.UNATTRIBUTED, cap.getValue().getKeyId());
        assertEquals(UsageStatDay.UNATTRIBUTED, cap.getValue().getOwnerMemberId());
    }

    @Test
    void dedupeQuery_shouldIncludeKeyIdCondition() {
        GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);
        when(statMapper.selectOne(any())).thenReturn(null);
        flush(event(9L, 7L), statMapper);
        ArgumentCaptor<Wrapper<GwUsageStatDayDO>> q = ArgumentCaptor.forClass(Wrapper.class);
        verify(statMapper).selectOne(q.capture());
        String sql = q.getValue().getSqlSegment();
        assertTrue(sql.contains("key_id ="), "查重键面必须含 key_id（同应用同别名不同密钥不得互并）: " + sql);
        var pairs = ((com.baomidou.mybatisplus.core.conditions.AbstractWrapper<GwUsageStatDayDO, ?, ?>) q.getValue())
                .getParamNameValuePairs();
        assertTrue(pairs.containsValue(9L), "键参数应带 keyId 值");
    }
}

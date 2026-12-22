package com.zone.llmgateway.infrastructure.persistence.repository;

import com.zone.llmgateway.infrastructure.persistence.mapper.GwUsageStatDayMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 3a 日账读原语（D3/D4）：预算月成本按组织范围 SUM、密钥日 token 汇总——
 * 空集合/空结果归零，DB 聚合不整表加载。
 */
class UsageStatSumTest {

    private final GwUsageStatDayMapper mapper = mock(GwUsageStatDayMapper.class);
    private final UsageStatRepositoryImpl repo = new UsageStatRepositoryImpl(mapper);

    @Test
    void sumCostByApps_emptyApps_shouldShortCircuitWithoutSql() {
        LocalDate d = LocalDate.now();
        assertEquals(BigDecimal.ZERO, repo.sumCostByApps(List.of(), d, d));
        verify(mapper, never()).sumCostByAppIds(any(), any(), any());
    }

    @Test
    void sumCostByApps_nullDbResult_shouldReturnZero() {
        LocalDate d = LocalDate.now();
        when(mapper.sumCostByAppIds(any(), any(), any())).thenReturn(null);
        assertEquals(BigDecimal.ZERO, repo.sumCostByApps(List.of(1L, 2L), d, d));
    }

    @Test
    void sumCostByApps_shouldPassThroughDbSum() {
        LocalDate s = LocalDate.now().withDayOfMonth(1);
        LocalDate e = LocalDate.now();
        when(mapper.sumCostByAppIds(any(), eq(s), eq(e))).thenReturn(new BigDecimal("12.34"));
        assertEquals(new BigDecimal("12.34"), repo.sumCostByApps(List.of(1L, 2L), s, e));
    }

    @Test
    void listByOwner_shouldFilterByOwnerSnapshotColumn() {
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new org.apache.ibatis.builder.MapperBuilderAssistant(new com.baomidou.mybatisplus.core.MybatisConfiguration(), ""),
                com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO.class);
        when(mapper.selectList(any())).thenReturn(List.of());
        repo.listByOwner(7L, LocalDate.now(), LocalDate.now());
        var cap = org.mockito.ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.Wrapper.class);
        org.mockito.Mockito.verify(mapper).selectList(cap.capture());
        org.junit.jupiter.api.Assertions.assertTrue(
                cap.getValue().getSqlSegment().contains("owner_member_id ="),
                "行集须按归属快照过滤: " + cap.getValue().getSqlSegment());
    }

    @Test
    void sumTotalTokensByKey_nullAndValue() {
        when(mapper.sumTotalTokensByKey(anyLong(), any())).thenReturn(null, 999L);
        assertEquals(0L, repo.sumTotalTokensByKey(7L, LocalDate.now()));
        assertEquals(999L, repo.sumTotalTokensByKey(7L, LocalDate.now()));
    }
}

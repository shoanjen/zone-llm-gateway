package com.zone.llmgateway.infrastructure.budget;

import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.gateway.UsageSnapshotQuery;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.UsageStatRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 3a D3/D4 快照缓存：预算月成本与密钥日 token 走「Redis 60s + 日账 SUM」，
 * 命中不触库、未命中回填、Redis 缺席直查降级、保存主动失效。
 */
class UsageSnapshotCacheImplTest {

    private final UsageStatRepository statRepository = mock(UsageStatRepository.class);
    private final AppRepository appRepository = mock(AppRepository.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final UsageSnapshotQuery query = new UsageSnapshotCacheImpl(statRepository, appRepository);

    private UsageSnapshotCacheImpl withRedis() {
        when(redis.opsForValue()).thenReturn(valueOps);
        ReflectionTestUtils.setField(query, "redis", redis);
        return (UsageSnapshotCacheImpl) query;
    }

    private App app(long id, long teamId) {
        App a = new App();
        a.setId(id);
        a.setTeamId(teamId);
        a.setStatus(1);
        return a;
    }

    @Test
    void monthCost_cacheHit_shouldNotTouchDb() {
        withRedis();
        when(valueOps.get(UsageSnapshotCacheImpl.budgetKey("APP", 5L))).thenReturn("7.20");
        assertEquals(new BigDecimal("7.20"), query.monthCost(UsageSnapshotQuery.TARGET_APP, 5L));
        verify(statRepository, never()).sumCostByApps(anyCollection(), any(), any());
    }

    @Test
    void monthCost_cacheMiss_shouldSumMonthWindowAndBackfill() {
        withRedis();
        when(valueOps.get(anyString())).thenReturn(null);
        when(statRepository.sumCostByApps(eq(List.of(5L)), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(new BigDecimal("3.10"));
        assertEquals(new BigDecimal("3.10"), query.monthCost(UsageSnapshotQuery.TARGET_APP, 5L));
        ArgumentCaptor<String> v = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq(UsageSnapshotCacheImpl.budgetKey("APP", 5L)), v.capture(), eq(Duration.ofSeconds(60)));
        assertEquals("3.10", v.getValue());
    }

    @Test
    void monthCost_teamTarget_shouldAggregateItsAppsIncludingDisabled() {
        withRedis();
        when(valueOps.get(anyString())).thenReturn(null);
        when(appRepository.findAll()).thenReturn(List.of(app(5L, 2L), app(6L, 2L), app(7L, 9L)));
        when(statRepository.sumCostByApps(eq(List.of(5L, 6L)), any(), any())).thenReturn(new BigDecimal("9.00"));
        assertEquals(new BigDecimal("9.00"), query.monthCost(UsageSnapshotQuery.TARGET_TEAM, 2L));
    }

    @Test
    void monthCost_noRedis_shouldFallbackToDirectSum() {
        when(statRepository.sumCostByApps(eq(List.of(5L)), any(), any())).thenReturn(new BigDecimal("1.50"));
        assertEquals(new BigDecimal("1.50"), query.monthCost(UsageSnapshotQuery.TARGET_APP, 5L));
    }

    @Test
    void invalidate_shouldDeleteBothSurfaces() {
        withRedis();
        query.invalidate(UsageSnapshotQuery.TARGET_APP, 5L);
        query.invalidateKey(8L);
        verify(redis, times(2)).delete(anyString());
        verify(redis).delete(UsageSnapshotCacheImpl.budgetKey("APP", 5L));
        verify(redis).delete(UsageSnapshotCacheImpl.keyTokenKey(8L, LocalDate.now()));
    }

    @Test
    void dayTokensForKey_cacheMiss_shouldReadDailyLedger() {
        withRedis();
        when(valueOps.get(UsageSnapshotCacheImpl.keyTokenKey(8L, LocalDate.now()))).thenReturn(null);
        when(statRepository.sumTotalTokensByKey(eq(8L), any(LocalDate.class))).thenReturn(12345L);
        assertEquals(12345L, query.dayTokensForKey(8L));
    }
}

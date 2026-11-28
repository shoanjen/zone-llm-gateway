package com.zone.llmgateway.infrastructure.persistence.repository;

import com.zone.llmgateway.domain.repository.QuotaUsageRepository;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAppMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwQuotaCheckpointMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 配额实时用量仓储（spec usage-governance R3/R4 单元面）：计数 / checkpoint 恢复 / 降级并回。
 */
class QuotaUsageRepositoryImplTest {

    private StringRedisTemplate redisWith(ValueOperations<String, String> ops) {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenReturn(ops);
        return redis;
    }

    @Test
    void record_shouldIncrBothPeriods() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        StringRedisTemplate redis = redisWith(ops);
        when(redis.hasKey(anyString())).thenReturn(true);
        QuotaUsageRepositoryImpl svc = new QuotaUsageRepositoryImpl(
                mock(GwQuotaCheckpointMapper.class), mock(GwAppMapper.class));
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "redis", redis);
        svc.record(1L, 42);
        verify(ops, atLeastOnce()).increment(anyString(), eq(42L));
    }

    @Test
    void ensureKey_shouldRestoreFromCheckpoint() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        StringRedisTemplate redis = redisWith(ops);
        when(redis.hasKey(anyString())).thenReturn(false);
        var cpMapper = mock(GwQuotaCheckpointMapper.class);
        var cp = new com.zone.llmgateway.infrastructure.persistence.dataobject.GwQuotaCheckpointDO();
        cp.setAppId(1L);
        cp.setPeriodType(QuotaUsageRepository.PERIOD_TYPE_DAY);
        cp.setPeriod("2026-11-13");
        cp.setTokensUsed(777L);
        when(cpMapper.selectOne(any())).thenReturn(cp);
        QuotaUsageRepositoryImpl svc = new QuotaUsageRepositoryImpl(cpMapper, mock(GwAppMapper.class));
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "redis", redis);
        when(ops.get(anyString())).thenReturn("777"); // SETNX 回填后可读取
        assertEquals(777, svc.usedOf(1L, QuotaUsageRepository.PERIOD_TYPE_DAY));
        verify(ops).setIfAbsent(anyString(), eq("777"), any(Duration.class));
    }

    @Test
    void redisDown_shouldDegradeToLocalCounterAndMerge() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RuntimeException("down"));
        QuotaUsageRepositoryImpl svc = new QuotaUsageRepositoryImpl(
                mock(GwQuotaCheckpointMapper.class), mock(GwAppMapper.class));
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "redis", redis);
        svc.record(3L, 10);
        svc.record(3L, 5);
        assertEquals(15, svc.usedOf(3L, QuotaUsageRepository.PERIOD_TYPE_DAY));
        // 恢复后并入（doReturn 避免 stubbing 触发 thenThrow）
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        Mockito.doReturn(ops).when(redis).opsForValue();
        when(redis.hasKey(anyString())).thenReturn(true);
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(svc, "flushLocalFallback", 3L);
        verify(ops, atLeastOnce()).increment(anyString(), eq(15L));
    }
}

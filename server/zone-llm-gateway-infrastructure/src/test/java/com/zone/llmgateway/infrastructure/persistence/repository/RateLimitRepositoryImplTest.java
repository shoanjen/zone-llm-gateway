package com.zone.llmgateway.infrastructure.persistence.repository;

import com.zone.llmgateway.domain.service.ConcurrencyLimiter;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 限流仓储：QPM Redis 路径 / 异常降级本地路径 / 并发计数（spec usage-governance R1/R2 单元面）。
 */
class RateLimitRepositoryImplTest {

    @Test
    void concurrencyLimiter_shouldAcquireAndRelease() {
        ConcurrencyLimiter limiter = new ConcurrencyLimiter();
        for (int i = 0; i < 3; i++) {
            assertTrue(limiter.tryAcquire(1L, 3));
        }
        assertFalse(limiter.tryAcquire(1L, 3), "第 4 个应超并发");
        assertEquals(3, limiter.activeOf(1L));
        limiter.release(1L);
        assertTrue(limiter.tryAcquire(1L, 3));
        // limit<=0 视为不限
        assertTrue(limiter.tryAcquire(2L, 0));
    }

    @Test
    void rateLimit_redisPath_shouldCountByLuaResult() {
        StringRedisTemplate redis = Mockito.mock(StringRedisTemplate.class);
        RateLimitRepositoryImpl limiter = new RateLimitRepositoryImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(limiter, "redis", redis);
        when(redis.execute(any(RedisScript.class), anyList(), anyString()))
                .thenReturn(1L, 2L, 3L);
        when(redis.opsForValue()).thenReturn(mock(org.springframework.data.redis.core.ValueOperations.class));
        when(redis.opsForValue().get(anyString())).thenReturn("3");
        assertTrue(limiter.tryAcquireQpm(7L, 2));
        assertTrue(limiter.tryAcquireQpm(7L, 2));
        assertFalse(limiter.tryAcquireQpm(7L, 2), "第 3 个应 429");
        assertEquals(3, limiter.currentQpmCount(7L, 2));
    }

    @Test
    void rateLimit_redisDown_shouldDegradeToLocalCounting() {
        StringRedisTemplate redis = Mockito.mock(StringRedisTemplate.class);
        RateLimitRepositoryImpl limiter = new RateLimitRepositoryImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(limiter, "redis", redis);
        when(redis.execute(any(RedisScript.class), anyList(), anyString()))
                .thenThrow(new RuntimeException("connection refused"));
        assertTrue(limiter.tryAcquireQpm(8L, 2));
        assertTrue(limiter.tryAcquireQpm(8L, 2));
        assertFalse(limiter.tryAcquireQpm(8L, 2), "降级本地计数后仍应限流");
        assertTrue(limiter.currentQpmCount(8L, 2) > 0);
    }
}

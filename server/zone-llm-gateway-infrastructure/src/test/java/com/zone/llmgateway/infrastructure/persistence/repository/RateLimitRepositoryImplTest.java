package com.zone.llmgateway.infrastructure.persistence.repository;

import com.zone.llmgateway.domain.service.ConcurrencyLimiter;
import com.zone.llmgateway.domain.valueobject.LimitSubject;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 限流仓储：QPM Redis 路径 / 异常降级本地路径 / 并发计数（spec usage-governance R1/R2 单元面）；
 * 批 3a D4 限流主体对象化：应用级旧键面不变（升级不丢窗口），密钥级新 k: 维度、双主体槽互不串扰。
 */
class RateLimitRepositoryImplTest {

    @Test
    void concurrencyLimiter_shouldAcquireAndRelease() {
        ConcurrencyLimiter limiter = new ConcurrencyLimiter();
        for (int i = 0; i < 3; i++) {
            assertTrue(limiter.tryAcquire(LimitSubject.app(1L), 3));
        }
        assertFalse(limiter.tryAcquire(LimitSubject.app(1L), 3), "第 4 个应超并发");
        assertEquals(3, limiter.activeOf(LimitSubject.app(1L)));
        limiter.release(LimitSubject.app(1L));
        assertTrue(limiter.tryAcquire(LimitSubject.app(1L), 3));
        // limit<=0 视为不限
        assertTrue(limiter.tryAcquire(LimitSubject.app(2L), 0));
    }

    @Test
    void concurrencyLimiter_appAndKeySameId_areIndependentSlots() {
        ConcurrencyLimiter limiter = new ConcurrencyLimiter();
        assertTrue(limiter.tryAcquire(LimitSubject.app(1L), 1));
        assertTrue(limiter.tryAcquire(LimitSubject.key(1L), 1), "同 id 的密钥维度不得复用应用槽");
        assertFalse(limiter.tryAcquire(LimitSubject.key(1L), 1));
        assertEquals(1, limiter.activeOf(LimitSubject.key(1L)));
        assertEquals(1, limiter.activeOf(LimitSubject.app(1L)));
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
        assertTrue(limiter.tryAcquireQpm(LimitSubject.app(7L), 2));
        assertTrue(limiter.tryAcquireQpm(LimitSubject.app(7L), 2));
        assertFalse(limiter.tryAcquireQpm(LimitSubject.app(7L), 2), "第 3 个应 429");
        assertEquals(3, limiter.currentQpmCount(LimitSubject.app(7L), 2));
    }

    @Test
    @SuppressWarnings("unchecked")
    void rateLimit_keySubject_shouldUsePrefixedKeySurface_appKeepsLegacy() {
        StringRedisTemplate redis = Mockito.mock(StringRedisTemplate.class);
        RateLimitRepositoryImpl limiter = new RateLimitRepositoryImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(limiter, "redis", redis);
        when(redis.execute(any(RedisScript.class), anyList(), anyString())).thenReturn(1L);
        limiter.tryAcquireQpm(LimitSubject.app(7L), 2);
        ArgumentCaptor<List<String>> appKeys = ArgumentCaptor.forClass(List.class);
        Mockito.verify(redis, Mockito.times(1)).execute(any(RedisScript.class), appKeys.capture(), anyString());
        assertTrue(appKeys.getValue().get(0).startsWith(RateLimitRepositoryImpl.KEY_PREFIX + "7:"),
                "应用级键面必须保持旧格式（升级不丢分钟窗口）: " + appKeys.getValue());

        limiter.tryAcquireQpm(LimitSubject.key(9L), 2);
        ArgumentCaptor<List<String>> keyKeys = ArgumentCaptor.forClass(List.class);
        Mockito.verify(redis, Mockito.times(2)).execute(any(RedisScript.class), keyKeys.capture(), anyString());
        String rendered = keyKeys.getAllValues().get(1).get(0);
        assertTrue(rendered.startsWith(RateLimitRepositoryImpl.KEY_PREFIX + "k:9:"),
                "密钥级应落 k: 新维度: " + rendered);
    }

    @Test
    void rateLimit_redisDown_shouldDegradeToLocalCounting() {
        StringRedisTemplate redis = Mockito.mock(StringRedisTemplate.class);
        RateLimitRepositoryImpl limiter = new RateLimitRepositoryImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(limiter, "redis", redis);
        when(redis.execute(any(RedisScript.class), anyList(), anyString()))
                .thenThrow(new RuntimeException("connection refused"));
        assertTrue(limiter.tryAcquireQpm(LimitSubject.app(8L), 2));
        assertTrue(limiter.tryAcquireQpm(LimitSubject.app(8L), 2));
        assertFalse(limiter.tryAcquireQpm(LimitSubject.app(8L), 2), "降级本地计数后仍应限流");
        assertTrue(limiter.currentQpmCount(LimitSubject.app(8L), 2) > 0);
    }
}

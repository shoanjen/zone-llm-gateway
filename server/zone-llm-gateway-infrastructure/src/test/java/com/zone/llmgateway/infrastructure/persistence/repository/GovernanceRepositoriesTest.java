package com.zone.llmgateway.infrastructure.persistence.repository;

import com.zone.llmgateway.common.config.GatewayProperties;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 拉黑 / 健康滑动窗口（spec llm-routing R3-R4 单元面）。
 */
class GovernanceRepositoriesTest {

    @Test
    void blacklist_redisPath_shouldSetAndQuery() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        BlacklistRepositoryImpl svc = new BlacklistRepositoryImpl(new GatewayProperties());
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "redis", redis);
        when(redis.hasKey(anyString())).thenReturn(true, false);
        when(redis.getExpire(anyString())).thenReturn(42L, -1L);
        when(redis.opsForValue()).thenReturn(mock(ValueOperations.class));

        svc.blacklist(1L, 60, BlacklistRepositoryImpl.REASON_RATE_LIMIT);
        verify(redis.opsForValue()).set(eq(BlacklistRepositoryImpl.KEY_PREFIX + "1"), anyString(), any(Duration.class));
        assertTrue(svc.isBlacklisted(1L));
        assertFalse(svc.isBlacklisted(1L));
        assertEquals(42, svc.remainingTtlSec(1L));
        assertEquals(-1, svc.remainingTtlSec(1L));
    }

    @Test
    void blacklist_localFallback_shouldWorkWithoutRedis() {
        BlacklistRepositoryImpl svc = new BlacklistRepositoryImpl(new GatewayProperties());
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "redis", null);
        svc.blacklist(2L, 1, BlacklistRepositoryImpl.REASON_HEALTH);
        assertTrue(svc.isBlacklisted(2L));
        assertTrue(svc.remainingTtlSec(2L) <= 1);
        assertEquals(BlacklistRepositoryImpl.REASON_HEALTH, svc.reasonOf(2L));
    }

    @Test
    void balanceFail_shouldLongBlacklistAtThreshold() {
        GatewayProperties props = new GatewayProperties();
        props.getFailover().setBalanceFailThreshold(2);
        props.getFailover().setBalanceFailBlacklistSec(600);
        BlacklistRepositoryImpl svc = new BlacklistRepositoryImpl(props);
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "redis", null);
        assertFalse(svc.recordBalanceFail(3L), "第 1 次 402 未达阈值");
        assertTrue(svc.recordBalanceFail(3L), "第 2 次 402 达阈值触发长拉黑");
        assertTrue(svc.isBlacklisted(3L));
    }

    @Test
    void healthWindow_shouldTriggerBlacklistAtFailRate() {
        GatewayProperties props = new GatewayProperties();
        props.getFailover().setHealthMinSamples(3);
        props.getFailover().setHealthFailRate(0.5);
        props.getFailover().setBlacklistTtlSec(60);
        BlacklistRepositoryImpl blacklist = new BlacklistRepositoryImpl(props);
        org.springframework.test.util.ReflectionTestUtils.setField(blacklist, "redis", null);
        ChannelHealthRepositoryImpl health = new ChannelHealthRepositoryImpl(props, blacklist);
        health.record(4L, false);
        health.record(4L, true);
        health.record(4L, true);
        assertTrue(blacklist.isBlacklisted(4L), "失败率 2/3 ≥ 0.5 且样本 ≥ 3 应触发拉黑");
        assertEquals(BlacklistRepositoryImpl.REASON_HEALTH, blacklist.reasonOf(4L));
        int[] win = health.snapshotOf(4L);
        assertEquals(3, win[0]);
        assertEquals(2, win[1]);
    }

    @Test
    void healthWindow_lowSample_shouldNotTrigger() {
        GatewayProperties props = new GatewayProperties();
        props.getFailover().setHealthMinSamples(5);
        BlacklistRepositoryImpl blacklist = new BlacklistRepositoryImpl(props);
        org.springframework.test.util.ReflectionTestUtils.setField(blacklist, "redis", null);
        ChannelHealthRepositoryImpl health = new ChannelHealthRepositoryImpl(props, blacklist);
        health.record(5L, true);
        health.record(5L, true);
        assertFalse(blacklist.isBlacklisted(5L), "样本不足不应触发拉黑");
    }
}

package com.zone.llmgateway.infrastructure.persistence.repository;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.repository.BlacklistRepository;
import com.zone.middleware.log.ZoneLog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 渠道拉黑仓储实现（spec llm-routing R3）：Redis lg:bl:{channelId}（TTL 即剩余拉黑时间）；
 * 402 连续 N 次触发长拉黑并通知；Redis 不可用降级本地 Map。key/阈值口径与旧 BlacklistService 一致。
 */
@Service
public class BlacklistRepositoryImpl implements BlacklistRepository {

    public static final String KEY_PREFIX = "lg:bl:";
    public static final String BALANCE_COUNTER_PREFIX = "lg:c402:";
    public static final String REASON_RATE_LIMIT = "rate_limited";
    public static final String REASON_BALANCE = "balance_exhausted";
    public static final String REASON_HEALTH = "health_fail_rate";
    private final GatewayProperties props;
    private final Map<Long, Long> localBlacklistUntil = new ConcurrentHashMap<>();
    private final Map<Long, Long> localBalanceCounter = new ConcurrentHashMap<>();
    @Autowired(required = false)
    private StringRedisTemplate redis;

    public BlacklistRepositoryImpl(GatewayProperties props) {
        this.props = props;
    }

    @Override
    public void blacklist(Long channelId, int ttlSec, String reason) {
        if (redis != null) {
            try {
                redis.opsForValue().set(KEY_PREFIX + channelId, reason, Duration.ofSeconds(Math.max(ttlSec, 1)));
                ZoneLog.info("BlacklistRepositoryImpl", "blacklist", "渠道 {} 拉黑 {}s 原因={}", channelId, ttlSec, reason);
                return;
            } catch (Exception e) {
                ZoneLog.error("BlacklistRepositoryImpl", "blacklist", "Redis 不可用，拉黑降级为本地: {}", e.toString());
            }
        }
        localBlacklistUntil.put(channelId, System.currentTimeMillis() + ttlSec * 1000L);
    }

    @Override
    public boolean isBlacklisted(Long channelId) {
        if (redis != null) {
            try {
                return Boolean.TRUE.equals(redis.hasKey(KEY_PREFIX + channelId));
            } catch (Exception ignore) {
                // 降级本地
            }
        }
        Long until = localBlacklistUntil.get(channelId);
        if (until != null && until > System.currentTimeMillis()) {
            return true;
        }
        if (until != null) {
            localBlacklistUntil.remove(channelId);
        }
        return false;
    }

    @Override
    public long remainingTtlSec(Long channelId) {
        if (redis != null) {
            try {
                Long ttl = redis.getExpire(KEY_PREFIX + channelId);
                return ttl == null || ttl < 0 ? -1 : ttl;
            } catch (Exception ignore) {
                // 降级本地
            }
        }
        Long until = localBlacklistUntil.get(channelId);
        return until == null || until <= System.currentTimeMillis() ? -1 : (until - System.currentTimeMillis()) / 1000;
    }

    @Override
    public String reasonOf(Long channelId) {
        if (redis != null) {
            try {
                return redis.opsForValue().get(KEY_PREFIX + channelId);
            } catch (Exception ignore) {
                // 降级
            }
        }
        return localBlacklistUntil.containsKey(channelId) ? REASON_HEALTH : null;
    }

    @Override
    public boolean recordBalanceFail(Long channelId) {
        String key = BALANCE_COUNTER_PREFIX + channelId;
        long count;
        if (redis != null) {
            try {
                Long c = redis.opsForValue().increment(key);
                redis.expire(key, Duration.ofMinutes(15));
                count = c == null ? 1 : c;
            } catch (Exception e) {
                count = localBalanceCounter.merge(channelId, 1L, Long::sum);
            }
        } else {
            count = localBalanceCounter.merge(channelId, 1L, Long::sum);
        }
        if (count >= props.getFailover().getBalanceFailThreshold()) {
            blacklist(channelId, props.getFailover().getBalanceFailBlacklistSec(), REASON_BALANCE);
            if (redis != null) {
                try {
                    redis.delete(key);
                } catch (Exception ignore) {
                    // 计数清理失败无碍（长拉黑已生效）
                }
            }
            localBalanceCounter.remove(channelId);
            return true;
        }
        return false;
    }
}

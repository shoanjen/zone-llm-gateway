package com.zone.llmgateway.infrastructure.persistence.repository;

import com.zone.llmgateway.domain.repository.RateLimitRepository;
import com.zone.llmgateway.domain.valueobject.LimitSubject;
import com.zone.middleware.log.ZoneLog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * QPM 限流仓储实现（FR-14 / spec usage-governance R1）：Redis 分钟级固定窗口（Lua 原子）；
 * Redis 不可用降级为单机本地计数 + 告警日志，恢复后自动回切。key 口径与旧 RateLimiter 一致。
 */
@Service
public class RateLimitRepositoryImpl implements RateLimitRepository {

    public static final String KEY_PREFIX = "lg:rl:qpm:";
    private static final DateTimeFormatter MINUTE_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

    private static final DefaultRedisScript<Long> INCR_WINDOW = new DefaultRedisScript<>("""
            local c = redis.call('INCR', KEYS[1])
            if c == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            return c""", Long.class);
    /**
     * Redis 故障期间的本地窗口降级
     */
    private final Map<String, Window> localWindows = new ConcurrentHashMap<>();
    @Autowired(required = false)
    private StringRedisTemplate redis;
    private volatile long lastWarnAt = 0;

    @Override
    public long currentQpmCount(LimitSubject subject, int limit) {
        String key = KEY_PREFIX + subject.token() + ":" + LocalDateTime.now().format(MINUTE_FMT);
        if (redis != null) {
            try {
                String v = redis.opsForValue().get(key);
                return v == null ? 0 : Long.parseLong(v);
            } catch (Exception e) {
                degrade(e);
            }
        }
        Window w = localWindows.get(key);
        return w == null ? 0 : w.count.get();
    }

    @Override
    public boolean tryAcquireQpm(LimitSubject subject, int qpmLimit) {
        if (qpmLimit <= 0) {
            return true;
        }
        String key = KEY_PREFIX + subject.token() + ":" + LocalDateTime.now().format(MINUTE_FMT);
        if (redis != null) {
            try {
                Long c = redis.execute(INCR_WINDOW, List.of(key), "130");
                return c != null && c <= qpmLimit;
            } catch (Exception e) {
                degrade(e);
            }
        }
        Window w = localWindows.computeIfAbsent(key, k -> new Window());
        return w.count.incrementAndGet() <= qpmLimit;
    }

    private void degrade(Exception e) {
        long now = System.currentTimeMillis();
        if (now - lastWarnAt > 60_000) {
            lastWarnAt = now;
            ZoneLog.error("RateLimitRepositoryImpl", "degrade", "Redis 不可用，QPM 限流降级为单机本地计数: {}", e.toString());
        }
    }

    private static final class Window {
        final AtomicLong count = new AtomicLong();
    }
}

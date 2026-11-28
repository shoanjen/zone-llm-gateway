package com.zone.llmgateway.infrastructure.persistence.repository;

import com.zone.llmgateway.domain.repository.LoginGuardRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败防护实现：Redis 计数（lg:login:fail:{source}）+ 本地降级 + 锁定截止时间。
 */
@Service
public class LoginGuardRepositoryImpl implements LoginGuardRepository {

    public static final String KEY_PREFIX = "lg:login:fail:";
    private static final long LOCK_MS = 10 * 60 * 1000L;
    private final Map<String, long[]> local = new ConcurrentHashMap<>(); // [count, lockedUntilMs]
    @Autowired(required = false)
    private StringRedisTemplate redis;

    @Override
    public int failCount(String source) {
        if (redis != null) {
            try {
                String v = redis.opsForValue().get(KEY_PREFIX + source);
                return v == null ? 0 : Integer.parseInt(v);
            } catch (Exception ignore) {
                // 降级本地
            }
        }
        long[] s = local.get(source);
        return s == null || s[1] <= System.currentTimeMillis() ? 0 : (int) s[0];
    }

    @Override
    public long lockedUntilEpochMs(String source) {
        long[] s = local.get(source);
        if (s != null && s[1] > System.currentTimeMillis()) {
            return s[1];
        }
        if (s != null) {
            local.remove(source);
        }
        return 0;
    }

    @Override
    public int recordFail(String source) {
        int count;
        if (redis != null) {
            try {
                Long c = redis.opsForValue().increment(KEY_PREFIX + source);
                redis.expire(KEY_PREFIX + source, Duration.ofMinutes(10));
                count = c == null ? 1 : c.intValue();
            } catch (Exception e) {
                count = recordLocal(source);
            }
        } else {
            count = recordLocal(source);
        }
        if (count >= 5) {
            long[] s = local.computeIfAbsent(source, k -> new long[2]);
            s[0] = count;
            s[1] = System.currentTimeMillis() + LOCK_MS;
        }
        return count;
    }

    private int recordLocal(String source) {
        long[] s = local.computeIfAbsent(source, k -> new long[2]);
        s[0] = s[0] + 1;
        return (int) s[0];
    }

    @Override
    public void clear(String source) {
        local.remove(source);
        if (redis != null) {
            try {
                redis.delete(KEY_PREFIX + source);
            } catch (Exception ignore) {
                // 忽略
            }
        }
    }
}

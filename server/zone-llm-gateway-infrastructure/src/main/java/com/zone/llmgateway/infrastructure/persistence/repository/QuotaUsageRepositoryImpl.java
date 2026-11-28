package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zone.llmgateway.domain.repository.QuotaUsageRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAppDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwQuotaCheckpointDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAppMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwQuotaCheckpointMapper;
import com.zone.middleware.log.ZoneLog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Token 配额实时用量仓储实现（FR-15 / spec usage-governance R3/R4）：
 * Redis 实时计数（lg:quota:day|mon:{app}:{period}）+ 每分钟 MySQL checkpoint；
 * Redis 数据丢失从 checkpoint 恢复（SETNX 回填）；Redis 不可用降级本地计数。
 * key 口径与周期常量与旧 QuotaService 完全一致（行为保持）。
 */
@Service
public class QuotaUsageRepositoryImpl implements QuotaUsageRepository {

    public static final String DAY_PREFIX = "lg:quota:day:";
    public static final String MON_PREFIX = "lg:quota:mon:";
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter MON_FMT = DateTimeFormatter.ofPattern("yyyy-MM");
    private final GwQuotaCheckpointMapper checkpointMapper;
    private final GwAppMapper appMapper;
    /**
     * Redis 故障期本地降级计数（appId → 累计 tokens，恢复时一次性并入 Redis）
     */
    private final Map<Long, AtomicLong> localFallback = new ConcurrentHashMap<>();
    @Autowired(required = false)
    private StringRedisTemplate redis;
    private volatile long lastWarnAt = 0;

    public QuotaUsageRepositoryImpl(GwQuotaCheckpointMapper checkpointMapper, GwAppMapper appMapper) {
        this.checkpointMapper = checkpointMapper;
        this.appMapper = appMapper;
    }

    @Override
    public long usedOf(long appId, int periodType) {
        String period = periodOf(periodType);
        if (redis != null) {
            try {
                ensureKey(appId, periodType, period);
                String v = redis.opsForValue().get(keyOf(appId, periodType, period));
                return v == null ? 0 : Long.parseLong(v);
            } catch (Exception e) {
                warnDegrade(e);
            }
        }
        AtomicLong local = localFallback.get(appId);
        return local == null ? 0 : local.get();
    }

    @Override
    public void record(long appId, long tokens) {
        if (tokens <= 0) {
            return;
        }
        if (redis != null) {
            try {
                ensureKey(appId, PERIOD_TYPE_DAY, LocalDate.now().format(DAY_FMT));
                ensureKey(appId, PERIOD_TYPE_MON, LocalDateTime.now().format(MON_FMT));
                redis.opsForValue().increment(keyOf(appId, PERIOD_TYPE_DAY, LocalDate.now().format(DAY_FMT)), tokens);
                redis.opsForValue().increment(keyOf(appId, PERIOD_TYPE_MON, LocalDateTime.now().format(MON_FMT)), tokens);
                redis.expire(keyOf(appId, PERIOD_TYPE_DAY, LocalDate.now().format(DAY_FMT)), Duration.ofDays(2));
                redis.expire(keyOf(appId, PERIOD_TYPE_MON, LocalDateTime.now().format(MON_FMT)), Duration.ofDays(40));
                flushLocalFallback(appId);
                return;
            } catch (Exception e) {
                warnDegrade(e);
            }
        }
        localFallback.computeIfAbsent(appId, k -> new AtomicLong()).addAndGet(tokens);
    }

    /**
     * 每分钟把 Redis 计数落 checkpoint（恢复用）。
     */
    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void flushCheckpoints() {
        for (GwAppDO app : appMapper.selectList(null)) {
            try {
                upsertCheckpoint(app.getId(), PERIOD_TYPE_DAY, LocalDate.now().format(DAY_FMT), usedOf(app.getId(), PERIOD_TYPE_DAY));
                upsertCheckpoint(app.getId(), PERIOD_TYPE_MON, LocalDateTime.now().format(MON_FMT), usedOf(app.getId(), PERIOD_TYPE_MON));
            } catch (Exception e) {
                ZoneLog.warn("QuotaUsageRepositoryImpl", "flushCheckpoints", "配额 checkpoint 落库失败 appId={}: {}", app.getId(), e.toString());
            }
        }
    }

    private void upsertCheckpoint(long appId, int periodType, String period, long used) {
        GwQuotaCheckpointDO existing = checkpointMapper.selectOne(new LambdaQueryWrapper<GwQuotaCheckpointDO>()
                .eq(GwQuotaCheckpointDO::getAppId, appId)
                .eq(GwQuotaCheckpointDO::getPeriodType, periodType)
                .eq(GwQuotaCheckpointDO::getPeriod, period));
        if (existing == null) {
            GwQuotaCheckpointDO cp = new GwQuotaCheckpointDO();
            cp.setAppId(appId);
            cp.setPeriodType(periodType);
            cp.setPeriod(period);
            cp.setTokensUsed(used);
            checkpointMapper.insert(cp);
        } else if (existing.getTokensUsed() != null && existing.getTokensUsed() != used) {
            existing.setTokensUsed(used);
            checkpointMapper.updateById(existing);
        } else if (existing.getTokensUsed() == null) {
            existing.setTokensUsed(used);
            checkpointMapper.updateById(existing);
        }
    }

    /**
     * Redis 缺 key 时从 checkpoint 回填（SETNX 原子，避免并发覆盖）。
     */
    private void ensureKey(long appId, int periodType, String period) {
        String key = keyOf(appId, periodType, period);
        if (Boolean.TRUE.equals(redis.hasKey(key))) {
            return;
        }
        long restored = 0;
        GwQuotaCheckpointDO cp = checkpointMapper.selectOne(new LambdaQueryWrapper<GwQuotaCheckpointDO>()
                .eq(GwQuotaCheckpointDO::getAppId, appId)
                .eq(GwQuotaCheckpointDO::getPeriodType, periodType)
                .eq(GwQuotaCheckpointDO::getPeriod, period));
        if (cp != null && cp.getTokensUsed() != null) {
            restored = cp.getTokensUsed();
        }
        redis.opsForValue().setIfAbsent(key, String.valueOf(restored),
                Duration.ofDays(periodType == PERIOD_TYPE_DAY ? 2 : 40));
        if (restored > 0) {
            ZoneLog.info("QuotaUsageRepositoryImpl", "ensureKey", "配额计数自 checkpoint 恢复 appId={} period={} restored={}", appId, period, restored);
        }
    }

    private void flushLocalFallback(long appId) {
        AtomicLong local = localFallback.remove(appId);
        if (local != null && local.get() > 0) {
            redis.opsForValue().increment(keyOf(appId, PERIOD_TYPE_DAY, LocalDate.now().format(DAY_FMT)), local.get());
            redis.opsForValue().increment(keyOf(appId, PERIOD_TYPE_MON, LocalDateTime.now().format(MON_FMT)), local.get());
            ZoneLog.info("QuotaUsageRepositoryImpl", "flushLocalFallback", "Redis 恢复，本地降级配额计数并入 appId={} tokens={}", appId, local.get());
        }
    }

    private String keyOf(long appId, int periodType, String period) {
        return (periodType == PERIOD_TYPE_DAY ? DAY_PREFIX : MON_PREFIX) + appId + ":" + period;
    }

    private String periodOf(int periodType) {
        return periodType == PERIOD_TYPE_DAY ? LocalDate.now().format(DAY_FMT) : LocalDateTime.now().format(MON_FMT);
    }

    private void warnDegrade(Exception e) {
        long now = System.currentTimeMillis();
        if (now - lastWarnAt > 60_000) {
            lastWarnAt = now;
            ZoneLog.error("QuotaUsageRepositoryImpl", "warnDegrade", "Redis 不可用，配额计数降级为本地: {}", e.toString());
        }
    }
}

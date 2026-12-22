package com.zone.llmgateway.infrastructure.budget;

import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.gateway.UsageSnapshotQuery;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.UsageStatRepository;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 用量快照缓存实现（批 3a D3/D4）：Redis 60s 短缓存 + 日账 SUM 真源；
 * Redis 缺席/异常降级直查日账（预算=软闸，分钟级滞后即设计口径）；预算/限额保存主动失效。
 * 键面：lg:budget:mon:{TYPE}:{id}:{yyyy-MM}（含账期，跨月天然换键）、lg:key:day:{keyId}:{yyyyMMdd}。
 */
@Service
@RequiredArgsConstructor
public class UsageSnapshotCacheImpl implements UsageSnapshotQuery {

    private static final Duration TTL = Duration.ofSeconds(60);
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final UsageStatRepository usageStatRepository;
    private final AppRepository appRepository;

    @Autowired(required = false)
    private StringRedisTemplate redis;

    /**
     * 预算月成本缓存键（测试与实现共用的渲染口）。
     *
     * @param targetType TEAM/APP
     * @param targetId   目标 id
     * @return 键
     */
    public static String budgetKey(String targetType, long targetId) {
        return "lg:budget:mon:" + targetType + ":" + targetId + ":" + java.time.YearMonth.now();
    }

    /**
     * 密钥日 token 快照缓存键。
     *
     * @param keyId 密钥 id
     * @param day   统计日
     * @return 键
     */
    public static String keyTokenKey(long keyId, LocalDate day) {
        return "lg:key:day:" + keyId + ":" + day.format(DAY_FMT);
    }

    @Override
    public BigDecimal monthCost(String targetType, long targetId) {
        String key = budgetKey(targetType, targetId);
        String cached = cacheGet(key);
        if (cached != null) {
            return new BigDecimal(cached);
        }
        LocalDate start = LocalDate.now().withDayOfMonth(1);
        LocalDate end = LocalDate.now();
        BigDecimal sum = usageStatRepository.sumCostByApps(appIdsOf(targetType, targetId), start, end);
        cachePut(key, sum.toPlainString());
        return sum;
    }

    @Override
    public long dayTokensForKey(long keyId) {
        String key = keyTokenKey(keyId, LocalDate.now());
        String cached = cacheGet(key);
        if (cached != null) {
            return Long.parseLong(cached);
        }
        long tokens = usageStatRepository.sumTotalTokensByKey(keyId, LocalDate.now());
        cachePut(key, String.valueOf(tokens));
        return tokens;
    }

    @Override
    public void invalidate(String targetType, long targetId) {
        cacheDelete(budgetKey(targetType, targetId));
    }

    @Override
    public void invalidateKey(long keyId) {
        cacheDelete(keyTokenKey(keyId, LocalDate.now()));
    }

    /** 目标范围的应用 id：项目=单应用；团队=其下全部应用（含停用，成本账不丢历史归属） */
    private List<Long> appIdsOf(String targetType, long targetId) {
        if (TARGET_APP.equals(targetType)) {
            return List.of(targetId);
        }
        return appRepository.findAll().stream()
                .filter(a -> a.getTeamId() != null && a.getTeamId() == targetId)
                .map(App::getId)
                .toList();
    }

    private String cacheGet(String key) {
        if (redis == null) {
            return null;
        }
        try {
            return redis.opsForValue().get(key);
        } catch (Exception e) {
            degrade("read", key, e);
            return null;
        }
    }

    private void cachePut(String key, String value) {
        if (redis == null) {
            return;
        }
        try {
            redis.opsForValue().set(key, value, TTL);
        } catch (Exception e) {
            degrade("write", key, e);
        }
    }

    private void cacheDelete(String key) {
        if (redis == null) {
            return;
        }
        try {
            redis.delete(key);
        } catch (Exception e) {
            degrade("delete", key, e);
        }
    }

    private void degrade(String op, String key, Exception e) {
        ZoneLog.warn(getClass().getSimpleName(), op, "用量快照缓存 {} 失败（直查日账兜底）key={}: {}", op, key, e.toString());
    }
}

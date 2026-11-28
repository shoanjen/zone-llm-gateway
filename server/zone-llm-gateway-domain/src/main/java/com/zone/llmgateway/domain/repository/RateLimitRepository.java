package com.zone.llmgateway.domain.repository;

/**
 * QPM 限流仓储（spec usage-governance R1）：Redis 分钟级固定窗口（Lua 原子）。
 * 实现方负责 Redis 不可用时降级为单机本地计数并告警，恢复后自动回切。
 */
public interface RateLimitRepository {

    /**
     * 尝试放行；false=超限应返回 429。limit≤0 直接放行。
     */
    boolean tryAcquireQpm(long appId, int qpmLimit);

    /**
     * 当前分钟计数（管理台配额页可读）；降级时返回本地窗口值。
     */
    long currentQpmCount(long appId, int limit);
}

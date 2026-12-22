package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.valueobject.LimitSubject;

/**
 * QPM 限流仓储（spec usage-governance R1 / 批 3a D4）：Redis 分钟级固定窗口（Lua 原子），
 * 按 {@link LimitSubject} 寻址——应用级旧键面不变，密钥级 k: 新维度。
 * 实现方负责 Redis 不可用时降级为单机本地计数并告警，恢复后自动回切。
 */
public interface RateLimitRepository {

    /**
     * 尝试放行；false=超限应返回 429。limit≤0 直接放行。
     *
     * @param subject 限流主体（应用级/密钥级）
     * @param qpmLimit 每分钟调用上限
     * @return true=放行 false=超限应返回 429
     */
    boolean tryAcquireQpm(LimitSubject subject, int qpmLimit);

    /**
     * 当前分钟计数（管理台配额页可读）；降级时返回本地窗口值。
     *
     * @param subject 限流主体
     * @param limit 分钟上限（当前实现未使用，保留参数位）
     * @return 当前分钟计数
     */
    long currentQpmCount(LimitSubject subject, int limit);
}

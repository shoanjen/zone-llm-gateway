package com.zone.llmgateway.domain.repository;

/**
 * 渠道拉黑仓储（spec llm-routing R3）：Redis 实现（值=原因，TTL 到期自动恢复）。
 */
public interface BlacklistRepository {

    /**
     * 渠道是否在黑名单内。
     */
    boolean isBlacklisted(Long channelId);

    /**
     * 拉黑指定时长（秒），到期自动恢复。
     */
    void blacklist(Long channelId, int ttlSec, String reason);

    /**
     * 记录一次余额失败（402）。
     *
     * @return true=连续失败已达阈值，应执行长拉黑
     */
    boolean recordBalanceFail(Long channelId);

    /**
     * 剩余拉黑秒数（监控面板展示）；未拉黑返回 -1。
     */
    long remainingTtlSec(Long channelId);

    /**
     * 拉黑原因（rate_limited/balance_exhausted/health_fail_rate）；未拉黑返回 null。
     */
    String reasonOf(Long channelId);
}

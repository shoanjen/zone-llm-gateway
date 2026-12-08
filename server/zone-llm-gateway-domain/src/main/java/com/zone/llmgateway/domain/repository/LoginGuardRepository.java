package com.zone.llmgateway.domain.repository;

/**
 * 登录失败防护仓储（spec admin-api R1）：Redis 计数（lg:login:fail:{source}）+ 本地降级。
 * 锁定规则（连续 5 次失败锁定 10 分钟）由应用服务执行。
 */
public interface LoginGuardRepository {

    /**
     * 当前连续失败次数（锁定期内有效）。
     *
     * @param source 防护维度标识（来源）
     * @return 当前连续失败次数
     */
    int failCount(String source);

    /**
     * 锁定截止时间戳（epoch ms）；未锁定返回 0。
     *
     * @param source 防护维度标识（来源）
     * @return 锁定截止 epoch ms，未锁定 0
     */
    long lockedUntilEpochMs(String source);

    /**
     * 记录一次失败；返回当前连续失败次数。
     *
     * @param source 防护维度标识（来源）
     * @return 记录后的连续失败次数
     */
    int recordFail(String source);

    /**
     * 清除失败计数（登录成功）。
     *
     * @param source 防护维度标识（来源）
     */
    void clear(String source);
}

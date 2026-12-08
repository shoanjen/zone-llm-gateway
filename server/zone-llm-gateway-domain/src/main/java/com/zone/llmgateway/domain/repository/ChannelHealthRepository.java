package com.zone.llmgateway.domain.repository;

/**
 * 渠道健康记录仓储（FR-16 / spec llm-routing R4）：1 分钟滑动窗口失败率统计；
 * record 内部执行熔断判定（失败率 ≥ 阈值且样本 ≥ 最小样本数 → 触发拉黑）。
 */
public interface ChannelHealthRepository {

    /**
     * 记录一次跳结果：failed=true 失败 / false 成功；实现内执行窗口熔断判定。
     *
     * @param channelId 渠道 id
     * @param failed true=失败 false=成功
     */
    void record(Long channelId, boolean failed);

    /**
     * 供监控面板：返回 [窗口样本数, 失败数]。
     *
     * @param channelId 渠道 id
     * @return [窗口样本数, 失败数]
     */
    int[] snapshotOf(Long channelId);
}

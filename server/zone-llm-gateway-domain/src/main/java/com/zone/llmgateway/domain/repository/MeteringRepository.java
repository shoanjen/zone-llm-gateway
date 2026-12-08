package com.zone.llmgateway.domain.repository;

/**
 * 计量管道运行状态（监控大盘）。
 */
public interface MeteringRepository {

    /**
     * 计量队列满累计丢弃数。
     *
     * @return 累计丢弃条数
     */
    long droppedCount();
}

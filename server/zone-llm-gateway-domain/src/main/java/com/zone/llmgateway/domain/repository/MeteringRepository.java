package com.zone.llmgateway.domain.repository;

/**
 * 计量管道运行状态（监控大盘）。
 */
public interface MeteringRepository {

    /**
     * 计量队列满累计丢弃数（计费行）。
     *
     * @return 累计丢弃条数
     */
    long droppedCount();

    /**
     * 失败访问行队列满累计丢弃数（失败行独立队列，占满不影响计费行）。
     *
     * @return 累计丢弃条数
     */
    long droppedFailureCount();

    /**
     * 失败访问行超出每秒发射上限累计抑制数。
     *
     * @return 累计抑制条数
     */
    long suppressedFailureCount();
}

package com.zone.llmgateway.domain.service;


import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;

/**
 * 实时监控窗口（FR-22 / spec admin-api R7）：
 * 进程内 1s 粒度环形窗口（300s），提供 QPS(60s)/错误率(5min)/活跃 SSE 连接数。
 */

public class MeterWindow {

    private static final int SECONDS = 300;
    private final AtomicLongArray requests = new AtomicLongArray(SECONDS);
    private final AtomicLongArray errors = new AtomicLongArray(SECONDS);
    private final AtomicLong activeStreams = new AtomicLong();

    /** 记录一次请求（成功/失败入当前秒槽，供 5 分钟错误率统计）。
         *
         * @param success 是否成功
         */
    public void recordRequest(boolean success) {
        int slot = slot();
        requests.incrementAndGet(slot);
        if (!success) {
            errors.incrementAndGet(slot);
        }
    }

    /** 流式开始（活跃流计数 +1）。 */
    public void streamOpened() {
        activeStreams.incrementAndGet();
    }

    /** 流式结束（活跃流计数 -1）。 */
    public void streamClosed() {
        activeStreams.decrementAndGet();
    }

    /** 当前活跃流数（监控快照）。
         *
         * @return 活跃流数
         */
    public long activeStreams() {
        return activeStreams.get();
    }

    /** 近 60 秒请求数（滑动窗口）。
         *
         * @return 60s 窗口计数
         */
    public long qpmRecent() {
        long sum = 0;
        for (int i = 0; i <= 59; i++) {
            sum += requests.get(slotAt(i));
        }
        return sum;
    }

    /** 近 5 分钟请求数（告警规则样本）。
         *
         * @return 5 分钟窗口计数
         */
    public long requests5m() {
        long sum = 0;
        for (int i = 0; i < SECONDS; i++) {
            sum += requests.get(i);
        }
        return sum;
    }

    /**
     * 最近 5 分钟错误率（0~1；无请求返回 0）。
     */
    public double errorRate5m() {
        long total = 0;
        long err = 0;
        for (int i = 0; i < SECONDS; i++) {
            total += requests.get(i);
            err += errors.get(i);
        }
        return total == 0 ? 0 : (double) err / total;
    }

    private int slot() {
        return slotAt(0);
    }

    private int slotAt(int secondsAgo) {
        long sec = System.currentTimeMillis() / 1000 - secondsAgo;
        return (int) (sec % SECONDS);
    }
}

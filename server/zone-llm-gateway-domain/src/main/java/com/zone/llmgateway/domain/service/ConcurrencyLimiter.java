package com.zone.llmgateway.domain.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 应用级并发限制（FR-14）：JVM 内计数器（虚拟线程承载，单机语义）。
 * 纯领域规则（无框架注解），Bean 由 infrastructure 配置注册。
 * acquire 成功后 MUST 在 finally 中 release。
 */
public class ConcurrencyLimiter {

    private final Map<Long, AtomicInteger> active = new ConcurrentHashMap<>();

    /** 尝试占用一个并发槽（JVM 内 per-app 计数，CAS 循环）。
         *
         * @param appId 应用 id
         * @param limit 并发上限（≤0 直接放行）
         * @return false = 已占满应拒绝
         */
    public boolean tryAcquire(long appId, int limit) {
        if (limit <= 0) {
            return true;
        }
        AtomicInteger counter = active.computeIfAbsent(appId, k -> new AtomicInteger());
        for (; ; ) {
            int v = counter.get();
            if (v >= limit) {
                return false;
            }
            if (counter.compareAndSet(v, v + 1)) {
                return true;
            }
        }
    }

    /** 释放并发槽（无 TTL 计数器，调用方必须在收尾路径调用防泄漏）。
         *
         * @param appId 应用 id
         */
    public void release(long appId) {
        AtomicInteger counter = active.get(appId);
        if (counter != null) {
            counter.decrementAndGet();
        }
    }

    /** 当前应用活跃并发数（监控展示）。
         *
         * @param appId 应用 id
         * @return 活跃计数
         */
    public int activeOf(long appId) {
        AtomicInteger counter = active.get(appId);
        return counter == null ? 0 : counter.get();
    }

    /**
     * 全站当前并发总量（实时监控大盘用）。
     */
    public int totalActive() {
        return active.values().stream().mapToInt(AtomicInteger::get).sum();
    }
}

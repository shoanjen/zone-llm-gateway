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

    public void release(long appId) {
        AtomicInteger counter = active.get(appId);
        if (counter != null) {
            counter.decrementAndGet();
        }
    }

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

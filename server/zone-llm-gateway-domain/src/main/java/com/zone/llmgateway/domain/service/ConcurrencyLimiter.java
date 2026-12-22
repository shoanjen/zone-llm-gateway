package com.zone.llmgateway.domain.service;

import com.zone.llmgateway.domain.valueobject.LimitSubject;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 并发限制（FR-14 / 批 3a D4）：JVM 内计数器按 {@link LimitSubject} 寻址（应用级旧语义、密钥级第二道闸）。
 * 纯领域规则（无框架注解），Bean 由 infrastructure 配置注册。
 * acquire 成功后 MUST 在 finally 中 release。
 */
public class ConcurrencyLimiter {

    private final Map<String, AtomicInteger> active = new ConcurrentHashMap<>();

    /** 尝试占用一个并发槽（JVM 内 per-subject 计数，CAS 循环）。
         *
         * @param subject 限流主体（应用级/密钥级）
         * @param limit 并发上限（≤0 直接放行）
         * @return false = 已占满应拒绝
         */
    public boolean tryAcquire(LimitSubject subject, int limit) {
        if (limit <= 0) {
            return true;
        }
        AtomicInteger counter = active.computeIfAbsent(subject.token(), k -> new AtomicInteger());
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
         * @param subject 限流主体
         */
    public void release(LimitSubject subject) {
        AtomicInteger counter = active.get(subject.token());
        if (counter != null) {
            counter.decrementAndGet();
        }
    }

    /** 当前主体活跃并发数（监控展示）。
         *
         * @param subject 限流主体
         * @return 活跃计数
         */
    public int activeOf(LimitSubject subject) {
        AtomicInteger counter = active.get(subject.token());
        return counter == null ? 0 : counter.get();
    }

    /**
     * 全站当前并发总量（实时监控大盘用）。
     */
    public int totalActive() {
        return active.values().stream().mapToInt(AtomicInteger::get).sum();
    }
}

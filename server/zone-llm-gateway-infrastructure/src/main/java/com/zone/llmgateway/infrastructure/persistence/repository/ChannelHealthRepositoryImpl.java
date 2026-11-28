package com.zone.llmgateway.infrastructure.persistence.repository;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.repository.BlacklistRepository;
import com.zone.llmgateway.domain.repository.ChannelHealthRepository;
import com.zone.middleware.log.ZoneLog;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 渠道健康滑动窗口实现（FR-16 / spec llm-routing R4）：1 分钟窗口失败率统计；
 * 失败率 ≥ 阈值且样本 ≥ 最小样本数 → 触发拉黑（经 BlacklistRepository 执行）。
 * 窗口语义与旧 HealthRecorder 一致。
 */
@Service
public class ChannelHealthRepositoryImpl implements ChannelHealthRepository {

    private static final long WINDOW_MS = 60_000;

    private final GatewayProperties props;
    private final BlacklistRepository blacklistRepository;

    /**
     * 每渠道最近 1 分钟的成败采样（true=失败）
     */
    private final Map<Long, Deque<Sample>> windows = new ConcurrentHashMap<>();

    public ChannelHealthRepositoryImpl(GatewayProperties props, BlacklistRepository blacklistRepository) {
        this.props = props;
        this.blacklistRepository = blacklistRepository;
    }

    @Override
    public void record(Long channelId, boolean failed) {
        long now = System.currentTimeMillis();
        Deque<Sample> deque = windows.computeIfAbsent(channelId, k -> new ArrayDeque<>());
        synchronized (deque) {
            deque.addLast(new Sample(failed, now));
            while (!deque.isEmpty() && now - deque.peekFirst().at() > WINDOW_MS) {
                deque.pollFirst();
            }
            int fails = 0;
            for (Sample s : deque) {
                if (s.failed()) {
                    fails++;
                }
            }
            int total = deque.size();
            if (total >= props.getFailover().getHealthMinSamples()
                    && (double) fails / total >= props.getFailover().getHealthFailRate()
                    && !blacklistRepository.isBlacklisted(channelId)) {
                ZoneLog.warn("ChannelHealthRepositoryImpl", "record", "渠道 {} 1min 失败率 {}/{} 超阈值，触发拉黑", channelId, fails, total);
                blacklistRepository.blacklist(channelId, props.getFailover().getBlacklistTtlSec(),
                        BlacklistRepositoryImpl.REASON_HEALTH);
            }
        }
    }

    @Override
    public int[] snapshotOf(Long channelId) {
        Deque<Sample> deque = windows.get(channelId);
        if (deque == null) {
            return new int[]{0, 0};
        }
        long now = System.currentTimeMillis();
        synchronized (deque) {
            while (!deque.isEmpty() && now - deque.peekFirst().at() > WINDOW_MS) {
                deque.pollFirst();
            }
            int fails = 0;
            for (Sample s : deque) {
                if (s.failed()) {
                    fails++;
                }
            }
            return new int[]{deque.size(), fails};
        }
    }

    public record Sample(boolean failed, long at) {
    }
}

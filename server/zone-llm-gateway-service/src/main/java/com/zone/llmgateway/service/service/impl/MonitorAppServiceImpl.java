package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.repository.BlacklistRepository;
import com.zone.llmgateway.domain.repository.ChannelHealthRepository;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import com.zone.llmgateway.domain.repository.MeteringRepository;
import com.zone.llmgateway.domain.service.ConcurrencyLimiter;
import com.zone.llmgateway.domain.service.MeterWindow;
import com.zone.llmgateway.service.response.MonitorChannelRes;
import com.zone.llmgateway.service.response.MonitorSnapshotRes;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import com.zone.llmgateway.service.service.MonitorAppService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 实时监控快照（FR-22 / spec admin-api R7）：QPS/并发/SSE 连接数/渠道状态灯/错误率。
 */
@Service
@RequiredArgsConstructor
public class MonitorAppServiceImpl implements MonitorAppService {

    private final MeterWindow meterWindow;
    private final MeteringRepository meteringRepository;
    private final ConcurrencyLimiter concurrencyLimiter;
    private final BlacklistRepository blacklistRepository;
    private final ChannelHealthRepository healthRepository;
    private final GatewayConfigRepository configRepository;
    /** 批 4：审计丢弃计数观测（domain 端口，infra Recorder 实现） */
    private final com.zone.llmgateway.domain.gateway.AuditSink auditSink;
    /** 监控快照：读进程内实时窗口（60s QPM/5min 请求量与错误率）与渠道健康滑动窗。 */
    public MonitorSnapshotRes snapshot() {
        return guard("snapshot", () -> doSnapshot());
    }

    private MonitorSnapshotRes doSnapshot() {
        List<MonitorChannelRes> channels = new ArrayList<>();
        for (var ci : configRepository.snapshot().channels().values()) {
            int status = ci.effectiveStatus();
            long ttl = blacklistRepository.remainingTtlSec(ci.channel().getId());
            String healthState;
            Long blacklistTtlSec = null;
            String blacklistReason = null;
            if (status == 0) {
                healthState = "disabled";
            } else if (status == 2) {
                healthState = "unconfigured";
            } else if (ttl >= 0) {
                healthState = "blacklisted";
                blacklistTtlSec = ttl;
                blacklistReason = blacklistRepository.reasonOf(ci.channel().getId());
            } else {
                healthState = "online";
            }
            int[] win = healthRepository.snapshotOf(ci.channel().getId());
            channels.add(new MonitorChannelRes(ci.channel().getId(), ci.channel().getCode(),
                    ci.channel().getName(), ci.channel().getProvider(), healthState,
                    win[0], win[1], blacklistTtlSec, blacklistReason));
        }
        return new MonitorSnapshotRes(meterWindow.qpmRecent(), meterWindow.requests5m(),
                meterWindow.errorRate5m(), meterWindow.activeStreams(), concurrencyLimiter.totalActive(),
                meteringRepository.droppedCount(), meteringRepository.droppedFailureCount(),
                meteringRepository.suppressedFailureCount(), auditSink.droppedCount(), channels);
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }

    private void guardRun(String method, Runnable action) {
        guard(method, () -> {
            action.run();
            return null;
        });
    }
}

package com.zone.llmgateway.service.manager;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.domain.gateway.UpstreamException;
import com.zone.llmgateway.domain.repository.BlacklistRepository;
import com.zone.llmgateway.domain.repository.ChannelHealthRepository;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import com.zone.llmgateway.domain.service.RouteSelector;
import com.zone.llmgateway.domain.valueobject.UpstreamAttempt;
import com.zone.llmgateway.domain.valueobject.UpstreamCall;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.domain.valueobject.UpstreamResult;
import com.zone.middleware.log.ZoneLog;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 容灾引擎（spec llm-routing R1/R2/R3）：候选规划 → 逐跳尝试 → 错误分类切换 → 拉黑/健康记录。
 * 流式模式以"首帧提交门"决定候选成败：首帧到达前失败/超时可切换，提交后错误随流传递。
 */
@Service
@RequiredArgsConstructor
public class FailoverEngine {

    private final GatewayConfigRepository configRepository;
    private final BlacklistRepository blacklistRepository;
    private final ChannelHealthRepository healthRecorder;
    private final com.zone.llmgateway.domain.gateway.UpstreamRegistry upstreamRegistry;
    private final GatewayProperties props;

    /**
     * 规划尝试序列（跳过拉黑/禁用/待配置；全跳过时黑名单网开一面）。
     */
    public List<PlannedAttempt> plan(String alias) {
        return plan(alias, null, null);
    }

    /**
     * 绑定感知规划（route-app-binding）：Key 绑定 → 应用默认 → 全局 alias 匹配 → model_not_found。
     */
    public List<PlannedAttempt> plan(String alias, Long apiKeyRouteId, Long appDefaultRouteId) {
        var snap = configRepository.snapshot();
        var resolution = com.zone.llmgateway.domain.service.RouteBindingResolver.resolve(snap, alias, apiKeyRouteId, appDefaultRouteId);
        com.zone.llmgateway.domain.valueobject.RouteView info = resolution.route();
        if (info == null) {
            throw new GatewayException(GatewayErrorCode.ROUTE_NOT_FOUND, "model alias not found: " + alias);
        }
        List<RouteSelector.Candidate> candidates = info.targets().stream()
                .map(t -> new RouteSelector.Candidate(
                        info.route().getId(),
                        t.channel().channel().getId(),
                        t.channel().channel().getCode(),
                        t.model().getId(),
                        t.model().getModelName(),
                        t.target().getPriority(),
                        t.target().getWeight(),
                        t.target().getDegraded() != null && t.target().getDegraded() == 1))
                .toList();
        int maxFailover = info.route().effectiveMaxFailover(props.getFailover().getMaxCandidates());
        // 全量过滤：禁用/待配置/拉黑
        List<RouteSelector.Candidate> plan = RouteSelector.plan(candidates, c -> {
            var ci = snap.channels().get(c.channelId());
            if (ci == null || ci.effectiveStatus() != com.zone.llmgateway.domain.valueobject.ChannelView.STATUS_ENABLED) {
                return true;
            }
            return blacklistRepository.isBlacklisted(c.channelId());
        }, maxFailover);
        if (plan.isEmpty()) {
            // 黑名单网开一面：仅放宽拉黑，禁用/待配置仍不可用（spec llm-routing R1）
            plan = RouteSelector.plan(candidates, c -> {
                var ci = snap.channels().get(c.channelId());
                return ci == null || ci.effectiveStatus() != com.zone.llmgateway.domain.valueobject.ChannelView.STATUS_ENABLED;
            }, maxFailover);
        }
        return plan.stream()
                .map(c -> new PlannedAttempt(c, snap.channels().get(c.channelId()), snap.models().get(c.modelId())))
                .toList();
    }

    /**
     * 非流式执行：逐跳尝试直到成功；候选穷尽抛 GatewayException（502/429）。
     */
    public NonStreamOutcome runNonStream(JSONObject body, String alias) {
        return runNonStream(body, alias, null, null);
    }

    /**
     * 绑定感知执行：apiKeyRouteId/appDefaultRouteId 见 plan 重载。
     */
    public NonStreamOutcome runNonStream(JSONObject body, String alias, Long apiKeyRouteId, Long appDefaultRouteId) {
        List<PlannedAttempt> planned = plan(alias, apiKeyRouteId, appDefaultRouteId);
        if (planned.isEmpty()) {
            throw new GatewayException(GatewayErrorCode.ALL_CHANNELS_FAILED, "无可用候选渠道（全部禁用/待配置）");
        }
        List<Attempt> records = new ArrayList<>();
        boolean allRateLimited = true;
        Exception lastError = null;
        for (PlannedAttempt pa : planned) {
            long start = System.currentTimeMillis();
            try {
                UpstreamResult result = adapter(pa).complete(buildCall(pa, body));
                int cost = (int) (System.currentTimeMillis() - start);
                healthRecorder.record(pa.getCandidate().channelId(), false);
                records.add(new Attempt(pa.getCandidate().channelId(), pa.getCandidate().channelCode(), "ok", cost));
                return new NonStreamOutcome(result, pa, records);
            } catch (UpstreamException e) {
                int cost = (int) (System.currentTimeMillis() - start);
                healthRecorder.record(pa.getCandidate().channelId(), true);
                records.add(new Attempt(pa.getCandidate().channelId(), pa.getCandidate().channelCode(),
                        e.getHttpStatus() == 0 ? (e.isTimeout() ? "timeout" : "network") : "http_" + e.getHttpStatus(), cost));
                handleFailureSideEffects(pa, e);
                if (!e.retryable()) {
                    throw new GatewayException(GatewayErrorCode.BAD_REQUEST, "upstream rejected request: " + brief(e))
                            .withAttempts(toUpstreamAttempts(records));
                }
                if (e.getHttpStatus() != 429) {
                    allRateLimited = false;
                }
                lastError = e;
            }
        }
        throw exhausted(allRateLimited, records, lastError);
    }

    /**
     * 流式执行：首帧提交门内失败/超时自动切换；提交后错误随流传递。
     * 必须在虚拟线程或独立调度线程上调用（内部有 latch 等待）。
     */
    public StreamSession runStream(JSONObject body, String alias, int firstFrameTimeoutMs) {
        return runStream(body, alias, firstFrameTimeoutMs, null, null);
    }

    /**
     * 绑定感知流式执行：apiKeyRouteId/appDefaultRouteId 见 plan 重载。
     */
    public StreamSession runStream(JSONObject body, String alias, int firstFrameTimeoutMs, Long apiKeyRouteId, Long appDefaultRouteId) {
        List<PlannedAttempt> planned = plan(alias, apiKeyRouteId, appDefaultRouteId);
        if (planned.isEmpty()) {
            throw new GatewayException(GatewayErrorCode.ALL_CHANNELS_FAILED, "无可用候选渠道（全部禁用/待配置）");
        }
        List<Attempt> records = new ArrayList<>();
        boolean allRateLimited = true;
        Exception lastError = null;
        for (PlannedAttempt pa : planned) {
            long start = System.currentTimeMillis();
            Sinks.Many<UpstreamFrame> sink = Sinks.many().unicast().onBackpressureBuffer();
            AtomicReference<Throwable> earlyError = new AtomicReference<>();
            CountDownLatch firstSignal = new CountDownLatch(1);
            Flux<UpstreamFrame> upstream;
            try {
                upstream = adapter(pa).stream(buildCall(pa, body));
            } catch (UpstreamException e) {
                records.add(recordFail(pa, start, e));
                handleFailureSideEffects(pa, e);
                if (!e.retryable()) {
                    throw new GatewayException(GatewayErrorCode.BAD_REQUEST, "upstream rejected request: " + brief(e))
                            .withAttempts(toUpstreamAttempts(records));
                }
                if (e.getHttpStatus() != 429) {
                    allRateLimited = false;
                }
                lastError = e;
                continue;
            }
            long sessionStart = start;
            Disposable sub = upstream.subscribe(
                    frame -> {
                        if (frame.isDone()) {
                            sink.tryEmitNext(frame);
                            sink.tryEmitComplete();
                        } else {
                            if (frame.getUsage() != null) {
                                sink.tryEmitNext(frame); // usage 帧同样透传
                            } else {
                                sink.tryEmitNext(frame);
                            }
                        }
                        firstSignal.countDown();
                    },
                    err -> {
                        earlyError.set(err);
                        firstSignal.countDown();
                        // 首帧后（会话已提交）上游出错：错误随流传递，订阅方据此写错误事件并收尾；
                        // 首帧前由门内逻辑处理，此 sink 随本次尝试作废，终止无副作用
                        sink.tryEmitError(err);
                    },
                    () -> {
                        sink.tryEmitComplete();
                        firstSignal.countDown();
                    });
            boolean committed;
            try {
                committed = firstSignal.await(Math.max(firstFrameTimeoutMs, 1000), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                sub.dispose();
                throw new GatewayException(GatewayErrorCode.INTERNAL_ERROR, "interrupted while awaiting first frame");
            }
            if (!committed) {
                sub.dispose();
                healthRecorder.record(pa.getCandidate().channelId(), true);
                UpstreamException te = UpstreamException.timeout("first frame timeout");
                records.add(recordFail(pa, start, te));
                handleFailureSideEffects(pa, te);
                lastError = te;
                continue;
            }
            Throwable early = earlyError.get();
            if (early != null) {
                sub.dispose();
                UpstreamException e = normalize(early);
                healthRecorder.record(pa.getCandidate().channelId(), true);
                records.add(recordFail(pa, start, e));
                handleFailureSideEffects(pa, e);
                if (!e.retryable()) {
                    throw new GatewayException(GatewayErrorCode.BAD_REQUEST, "upstream rejected request: " + brief(e))
                            .withAttempts(toUpstreamAttempts(records));
                }
                if (e.getHttpStatus() != 429) {
                    allRateLimited = false;
                }
                lastError = e;
                continue;
            }
            // 提交：首帧已到，剩余帧经 sink 传递；原订阅保留（dispose 会中断上游）
            healthRecorder.record(pa.getCandidate().channelId(), false);
            int cost = (int) (System.currentTimeMillis() - start);
            records.add(new Attempt(pa.getCandidate().channelId(), pa.getCandidate().channelCode(), "ok", cost));
            StreamSession session = new StreamSession(sink.asFlux(), sub, pa, records, sessionStart);
            return session;
        }
        throw exhausted(allRateLimited, records, lastError);
    }

    private Attempt recordFail(PlannedAttempt pa, long start, UpstreamException e) {
        return new Attempt(pa.getCandidate().channelId(), pa.getCandidate().channelCode(),
                e.getHttpStatus() == 0 ? (e.isTimeout() ? "timeout" : "network") : "http_" + e.getHttpStatus(),
                (int) (System.currentTimeMillis() - start));
    }

    private void handleFailureSideEffects(PlannedAttempt pa, UpstreamException e) {
        long channelId = pa.getCandidate().channelId();
        if (e.getHttpStatus() == 429) {
            blacklistRepository.blacklist(channelId, props.getFailover().getBlacklistTtlSec(), "rate_limited");
        } else if (e.getHttpStatus() == 402) {
            boolean longBlacklisted = blacklistRepository.recordBalanceFail(channelId);
            if (longBlacklisted) {
                // 站内通知退役：拉黑诊断日志保持原关键内容（平台 diag 流可检索）
                ZoneLog.error("FailoverEngine", "handleFailureSideEffects",
                        "渠道余额异常：渠道 {} 连续 402（余额不足），已长拉黑 {}s，建议充值或下线该渠道 channelId={}",
                        pa.getCandidate().channelCode(), props.getFailover().getBalanceFailBlacklistSec(), channelId);
            }
        }
    }

    private UpstreamCall buildCall(PlannedAttempt pa, JSONObject body) {
        var channel = pa.getChannel();
        JSONObject upstreamBody = body instanceof JSONObject ? body : new JSONObject();
        upstreamBody.put("model", pa.getModel().getModelName());
        return UpstreamCall.builder()
                .provider(channel.channel().getProvider())
                .channelId(channel.channel().getId())
                .channelCode(channel.channel().getCode())
                .model(pa.getModel().getModelName())
                .baseUrl(channel.channel().getBaseUrl())
                .apiKey(channel.apiKey())
                .body(upstreamBody)
                .connectTimeoutMs(props.getFailover().getConnectTimeoutMs())
                .responseTimeoutMs(channel.channel().getTimeoutMs() != null
                        ? channel.channel().getTimeoutMs() : props.getFailover().getResponseTimeoutMs())
                .streamIdleTimeoutMs(props.getFailover().getStreamIdleTimeoutMs())
                .mockConfig(channel.mockConfig())
                .build();
    }

    private com.zone.llmgateway.domain.gateway.LlmUpstream adapter(PlannedAttempt pa) {
        var provider = configRepository.snapshot().providers().get(pa.getChannel().channel().getProvider());
        if (provider == null) {
            throw new GatewayException(GatewayErrorCode.INTERNAL_ERROR,
                    "no adapter for provider: " + pa.getChannel().channel().getProvider());
        }
        return upstreamRegistry.get(provider.getAdapter())
                .orElseThrow(() -> new GatewayException(GatewayErrorCode.INTERNAL_ERROR,
                        "no adapter for provider: " + pa.getChannel().channel().getProvider()));
    }

    private GatewayException exhausted(boolean allRateLimited, List<Attempt> records, Exception lastError) {
        String last = records.isEmpty() ? "-" : records.get(records.size() - 1).channelCode();
        GatewayErrorCode code = allRateLimited ? GatewayErrorCode.ALL_RATE_LIMITED : GatewayErrorCode.ALL_CHANNELS_FAILED;
        return new GatewayException(code, "failover exhausted after " + records.size()
                + " candidates (last: " + last + "), reason: "
                + (lastError == null ? "unknown" : lastError.getMessage()))
                .withAttempts(toUpstreamAttempts(records));
    }

    /**
     * 每跳尝试转换为领域值对象（随失败异常带出，供失败访问行归因）。
     */
    private List<UpstreamAttempt> toUpstreamAttempts(List<Attempt> records) {
        return records.stream()
                .map(a -> new UpstreamAttempt(a.channelId(), a.channelCode(), a.gwCode(), a.costMs()))
                .toList();
    }

    private UpstreamException normalize(Throwable t) {
        if (t instanceof UpstreamException e) {
            return e;
        }
        return UpstreamException.network(t.toString(), t);
    }

    private String brief(UpstreamException e) {
        String body = e.getBodyExcerpt();
        return body == null || body.isBlank() ? e.getMessage() : e.getMessage() + " | " + body;
    }

    /**
     * 单跳尝试记录（attempts_json 元素）。
     */
    public record Attempt(Long channelId, String channelCode, String gwCode, int costMs) {
    }

    @Getter
    public static class PlannedAttempt {
        private final RouteSelector.Candidate candidate;
        private final com.zone.llmgateway.domain.valueobject.ChannelView channel;
        private final Model model;

        public PlannedAttempt(RouteSelector.Candidate candidate, com.zone.llmgateway.domain.valueobject.ChannelView channel, Model model) {
            this.candidate = candidate;
            this.channel = channel;
            this.model = model;
        }
    }

    @Getter
    public static class NonStreamOutcome {
        private final UpstreamResult result;
        private final PlannedAttempt attempt;
        private final List<Attempt> attempts;

        public NonStreamOutcome(UpstreamResult result, PlannedAttempt attempt, List<Attempt> attempts) {
            this.result = result;
            this.attempt = attempt;
            this.attempts = attempts;
        }

        public int retried() {
            return Math.max(attempts.size() - 1, 0);
        }
    }

    /**
     * 流式会话：提交后的帧流 + 计量累积。
     */
    @Getter
    public static class StreamSession {
        private final Flux<UpstreamFrame> frames;
        private final Disposable upstreamSubscription;
        private final PlannedAttempt attempt;
        private final List<Attempt> attempts;
        /**
         * 计量累积（usage/首帧耗时/内容长度/完成标记），由引擎订阅回调维护
         */
        private final UsageAgg agg = new UsageAgg();
        private final long startMs;

        public StreamSession(Flux<UpstreamFrame> frames, Disposable upstreamSubscription,
                             PlannedAttempt attempt, List<Attempt> attempts, long startMs) {
            this.frames = frames;
            this.upstreamSubscription = upstreamSubscription;
            this.attempt = attempt;
            this.attempts = attempts;
            this.startMs = startMs;
        }

        public int retried() {
            return Math.max(attempts.size() - 1, 0);
        }
    }

    /**
     * 流式计量累积（线程安全：引擎单订阅回调）。
     */
    public static class UsageAgg {
        public volatile com.alibaba.fastjson2.JSONObject usage;
        public volatile Integer ttftMs;
        public volatile boolean completed;
        public volatile int contentChars;
        public volatile boolean clientAborted;
    }
}

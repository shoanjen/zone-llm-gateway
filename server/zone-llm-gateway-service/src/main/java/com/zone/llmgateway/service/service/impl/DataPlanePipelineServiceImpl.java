package com.zone.llmgateway.service.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.domain.gateway.BudgetGuard;
import com.zone.llmgateway.domain.valueobject.BudgetDecision;
import com.zone.llmgateway.domain.event.UsageRecorded;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import com.zone.llmgateway.domain.repository.QuotaUsageRepository;
import com.zone.llmgateway.domain.repository.RateLimitRepository;
import com.zone.llmgateway.domain.service.ConcurrencyLimiter;
import com.zone.llmgateway.domain.service.MeterWindow;
import com.zone.llmgateway.domain.service.RouteBindingResolver;
import com.zone.llmgateway.domain.valueobject.ConfigSnapshot;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.domain.valueobject.UpstreamResult;
import com.zone.llmgateway.domain.valueobject.LimitSubject;
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.domain.valueobject.UpstreamAttempt;
import com.zone.llmgateway.service.manager.FailoverEngine;
import com.zone.llmgateway.service.request.DataPlaneFailureCmd;
import com.zone.llmgateway.service.request.PipelineCall;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import com.zone.llmgateway.service.service.DataPlanePipelineService;
import com.zone.middleware.common.util.JsonUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * 网关管道应用服务实现（design D1）：治理前置 → 容灾转发 → 计量 → 配额累加。
 * 依赖只含 domain 接口/领域服务与 common 配置（ArchUnit 规则 2 守护）。
 */
@Service
@RequiredArgsConstructor
public class DataPlanePipelineServiceImpl implements DataPlanePipelineService {

    /** 失败访问行里调用方请求的模型别名长度上限（调用方可控的入参，防止超长串落库与日志行） */
    private static final int ALIAS_MAX_LEN = 64;

    private final RateLimitRepository rateLimiter;
    private final ConcurrencyLimiter concurrencyLimiter;
    private final QuotaUsageRepository quotaRepository;
    private final FailoverEngine engine;
    private final GatewayConfigRepository configRepository;
    private final ApplicationEventPublisher events;
    private final MeterWindow meterWindow;
    private final GatewayProperties props;
    private final BudgetGuard budgetGuard;
    private final com.zone.llmgateway.domain.gateway.UsageSnapshotQuery usageSnapshot;

    /**
     * 治理前置（QPM/并发/配额预检），Playground 与数据面一致；返回 null=通过，异常=治理拒绝。
     */
    @Override
    public void checkGovernance(PipelineContext ctx) {
        guardRun("checkGovernance", () -> doCheckGovernance(ctx));
    }

    private void doCheckGovernance(PipelineContext ctx) {
        App app = ctx.getApp();
        int qpm = app.getQpmLimit() != null && app.getQpmLimit() > 0
                ? app.getQpmLimit() : props.getRatelimit().getDefaultQpm();
        if (!rateLimiter.tryAcquireQpm(LimitSubject.app(app.getId()), qpm)) {
            throw new GatewayException(GatewayErrorCode.RATE_LIMITED,
                    "rate limit exceeded: qpm=" + qpm + " (app: " + app.getAppCode() + ")");
        }
        int conc = app.getConcurrencyLimit() != null && app.getConcurrencyLimit() > 0
                ? app.getConcurrencyLimit() : props.getRatelimit().getDefaultConcurrency();
        if (!concurrencyLimiter.tryAcquire(LimitSubject.app(app.getId()), conc)) {
            throw new GatewayException(GatewayErrorCode.RATE_LIMITED,
                    "concurrency limit exceeded: " + conc + " (app: " + app.getAppCode() + ")");
        }
        boolean keySlot = false;
        try {
            keySlot = tryKeyGates(ctx);
            precheckQuota(app);
            precheckBudget(app);
        } catch (GatewayException e) {
            if (keySlot) {
                concurrencyLimiter.release(LimitSubject.key(ctx.getApiKeyId()));
            }
            concurrencyLimiter.release(LimitSubject.app(app.getId()));
            throw e;
        }
    }

    /**
     * 批 3a D4 密钥级公平使用第二道闸：QPM→日 token→并发（并发槽最后占用，拒绝路径免回滚）。
     *
     * @return true=密钥并发槽已占用（收尾/异常路径 MUST 对称释放）
     */
    private boolean tryKeyGates(PipelineContext ctx) {
        Long keyId = ctx.getApiKeyId();
        if (keyId == null) {
            return false;
        }
        String display = ctx.getKeyName() != null ? "\"" + ctx.getKeyName() + "\"" : "key #" + keyId;
        Integer qpm = ctx.getKeyQpmLimit();
        if (qpm != null && qpm > 0 && !rateLimiter.tryAcquireQpm(LimitSubject.key(keyId), qpm)) {
            throw new GatewayException(GatewayErrorCode.RATE_LIMITED,
                    "key " + display + " qpm limit exceeded: " + qpm + "/min");
        }
        Long daily = ctx.getKeyDailyTokenQuota();
        if (daily != null && daily > 0) {
            long used = usageSnapshot.dayTokensForKey(keyId);
            if (used >= daily) {
                throw new GatewayException(GatewayErrorCode.QUOTA_EXCEEDED, String.format(
                        "key %s daily token quota used=%d limit=%d (resets 00:00 +08:00, lag <=1min)",
                        display, used, daily));
            }
        }
        Integer kconc = ctx.getKeyConcurrencyLimit();
        if (kconc != null && kconc > 0) {
            if (!concurrencyLimiter.tryAcquire(LimitSubject.key(keyId), kconc)) {
                throw new GatewayException(GatewayErrorCode.RATE_LIMITED,
                        "key " + display + " concurrency limit exceeded: " + kconc);
            }
            return true;
        }
        return false;
    }

    /** 批 3a D5：预算硬停（项目层→团队层由 BudgetGuard 判定，未设预算热路径零新增查询）。 */
    private void precheckBudget(App app) {
        BudgetDecision decision = budgetGuard.blockingFor(app);
        if (decision == null) {
            return;
        }
        String used = decision.used().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        String limit = decision.limit().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        String message = BudgetDecision.LAYER_APP.equals(decision.layer())
                ? String.format("app \"%s\" monthly budget exceeded: ¥%s/¥%s", app.getAppCode(), used, limit)
                : String.format("team \"%s\" monthly budget exceeded: ¥%s/¥%s (via app \"%s\")",
                        decision.targetName(), used, limit, app.getAppCode());
        throw new GatewayException(GatewayErrorCode.BUDGET_EXCEEDED, message);
    }

    /**
     * 配额预检（规则在 App 实体，用量经仓储）：超限抛 QUOTA_EXCEEDED。
     */
    private void precheckQuota(App app) {
        if (app.getDailyTokenQuota() != null && app.getDailyTokenQuota() > 0) {
            long used = quotaRepository.usedOf(app.getId(), QuotaUsageRepository.PERIOD_TYPE_DAY);
            if (!app.withinDailyQuota(used)) {
                throw quotaExceeded("daily", used, app.getDailyTokenQuota());
            }
        }
        if (app.getMonthlyTokenQuota() != null && app.getMonthlyTokenQuota() > 0) {
            long used = quotaRepository.usedOf(app.getId(), QuotaUsageRepository.PERIOD_TYPE_MON);
            if (!app.withinMonthlyQuota(used)) {
                throw quotaExceeded("monthly", used, app.getMonthlyTokenQuota());
            }
        }
    }

    private GatewayException quotaExceeded(String type, long used, long limit) {
        return new GatewayException(GatewayErrorCode.QUOTA_EXCEEDED,
                String.format("quota exhausted: %s quota used=%d limit=%d", type, used, limit));
    }

    /**
     * 发布失败访问行的用量事件（零 token、零成本、无渠道），不累加配额。
     */
    @Override
    public void recordFailure(DataPlaneFailureCmd cmd) {
        guardRun("recordFailure", () -> doRecordFailure(cmd));
    }

    private void doRecordFailure(DataPlaneFailureCmd cmd) {
        PipelineContext ctx = cmd.ctx();
        GatewayException gw = cmd.failure() instanceof GatewayException g ? g : null;
        // 认证失败时还没有上下文：traceId 取认证阶段异常上带的
        String traceId = ctx != null ? ctx.getTraceId()
                : (gw != null && gw.getTraceId() != null ? gw.getTraceId() : "");
        java.util.List<UpstreamAttempt> attempts = gw == null ? java.util.List.of() : gw.getAttempts();
        // 非定码异常按内部错误口径落行
        UsageRecorded ev = UsageRecorded.builder()
                .traceId(traceId)
                .path(cmd.path())
                .appId(ctx == null ? null : ctx.getApp().getId())
                .apiKeyId(ctx == null ? null : ctx.getApiKeyId())
                .ownerMemberId(ctx == null || ctx.getOwnerMemberId() == null ? 0L : ctx.getOwnerMemberId())
                .clientIp(cmd.clientIp())
                .alias(cmd.requestedModel() == null ? "" : truncate(cmd.requestedModel(), ALIAS_MAX_LEN))
                .httpStatus(gw == null ? GatewayErrorCode.INTERNAL_ERROR.httpStatus() : gw.getErrorCode().httpStatus())
                .gwCode(gw == null ? GatewayErrorCode.INTERNAL_ERROR.code() : gw.getErrorCode().code())
                .promptTokens(0)
                .completionTokens(0)
                .totalTokens(0)
                .estimated(false)
                .latencyMs((int) cmd.latencyMs())
                .retried(Math.max(attempts.size() - 1, 0))
                .attemptsJson(toUpstreamAttemptsJson(attempts))
                .summary(cmd.summary())
                .cost(BigDecimal.ZERO)
                .callMode(cmd.stream() ? "stream" : "sync")
                .createdAt(LocalDateTime.now())
                .build();
        events.publishEvent(ev);
    }

    private static String truncate(String s, int max) {
        if (s.length() <= max) {
            return s;
        }
        // 不切断代理对：截断点落在高代理位时回退一位
        int end = Character.isHighSurrogate(s.charAt(max - 1)) ? max - 1 : max;
        return s.substring(0, end);
    }

    /**
     * 记录路由解析来源（KEY/APP/GLOBAL），供日志观测；观测失败不影响主流程。
     */
    private void recordRouteSource(PipelineCall call) {
        try {
            ConfigSnapshot snap = configRepository.snapshot();
            if (snap == null) {
                return;
            }
            var resolution = RouteBindingResolver.resolve(snap, call.ctx().getAlias(),
                    call.ctx().getApiKeyRouteId(), call.ctx().getApp().getDefaultRouteId());
            call.setRouteSource(resolution.source() == RouteBindingResolver.Source.NONE ? null : resolution.source().name());
        } catch (Exception ignore) {
            // 观测失败不影响主流程
        }
    }
    /** 释放并发槽（无 TTL 计数器，泄漏即永久占用——调用方必须在 finally/收尾路径调用）。 */
    @Override
    public void releaseConcurrency(PipelineContext ctx) {
        guardRun("releaseConcurrency", () -> doReleaseConcurrency(ctx));
    }

    private void doReleaseConcurrency(PipelineContext ctx) {
        concurrencyLimiter.release(LimitSubject.app(ctx.getApp().getId()));
        Integer kconc = ctx.getKeyConcurrencyLimit();
        if (ctx.getApiKeyId() != null && kconc != null && kconc > 0) {
            concurrencyLimiter.release(LimitSubject.key(ctx.getApiKeyId()));
        }
    }

    /**
     * 非流式执行（治理由调用方先做）：容灾 → 计量 → 配额累加。
     */
    @Override
    public NonStreamResult runNonStream(PipelineCall call) {
        return guard("runNonStream", () -> doRunNonStream(call));
    }

    private NonStreamResult doRunNonStream(PipelineCall call) {
        PipelineContext ctx = call.ctx();
        JSONObject body = call.body();
        recordRouteSource(call);
        FailoverEngine.NonStreamOutcome outcome = engine.runNonStream(body, ctx.getAlias(), ctx.getApiKeyRouteId(), ctx.getApp().getDefaultRouteId());
        UpstreamResult ur = outcome.getResult();
        Model model = outcome.getAttempt().getModel();

        JSONObject usage = ur.getUsage();
        boolean estimated = false;
        int promptTokens;
        int completionTokens;
        int totalTokens;
        if (usage != null && usage.getIntValue("total_tokens") > 0) {
            promptTokens = usage.getIntValue("prompt_tokens");
            completionTokens = usage.getIntValue("completion_tokens");
            totalTokens = usage.getIntValue("total_tokens");
        } else if (props.getMetering().isEstimateFallback()) {
            estimated = true;
            promptTokens = estimatePrompt(call);
            completionTokens = estimateCompletion(ur.getBody());
            totalTokens = promptTokens + completionTokens;
        } else {
            promptTokens = 0;
            completionTokens = 0;
            totalTokens = 0;
        }

        publishMetering(ctx, call, outcome.getAttempt(), model, 200, null, promptTokens, completionTokens,
                totalTokens, estimated, null, (int) ctx.elapsedMs(), outcome.getAttempts());
        if (totalTokens > 0) {
            quotaRepository.record(ctx.getApp().getId(), totalTokens);
        }
        return new NonStreamResult(ur.getBody(), outcome.getAttempt().getCandidate().channelCode(),
                String.valueOf(outcome.getAttempt().getCandidate().channelId()), outcome.retried(), ctx.getTraceId());
    }

    /**
     * 流式执行：治理由调用方先做；返回包装了计量的帧流（payload 为 data: 行负载）。
     */
    @Override
    public Flux<UpstreamFrame> runStream(PipelineCall call) {
        return guard("runStream", () -> doRunStream(call));
    }

    private Flux<UpstreamFrame> doRunStream(PipelineCall call) {
        return runStreamDetailed(call).frames();
    }

    /**
     * 流式 + 元数据（Playground 用）：结束后 meta 回填命中渠道/TTFT/tokens/切换次数；metaFuture 在 doFinally 完成时置值。
     */
    @Override
    public StreamRun runStreamDetailed(PipelineCall call) {
        return guard("runStreamDetailed", () -> doRunStreamDetailed(call));
    }

    private StreamRun doRunStreamDetailed(PipelineCall call) {
        PipelineContext ctx = call.ctx();
        JSONObject body = call.body();
        recordRouteSource(call);
        java.util.concurrent.CompletableFuture<java.util.Map<String, Object>> metaFuture = new java.util.concurrent.CompletableFuture<>();
        java.util.concurrent.atomic.AtomicReference<java.util.Map<String, Object>> meta =
                new java.util.concurrent.atomic.AtomicReference<>(new java.util.HashMap<>());
        FailoverEngine.StreamSession session = engine.runStream(body, ctx.getAlias(),
                props.getFailover().getStreamIdleTimeoutMs(),
                ctx.getApiKeyRouteId(), ctx.getApp().getDefaultRouteId());
        meterWindow.streamOpened();
        Model model = session.getAttempt().getModel();

        Flux<UpstreamFrame> monitored = session.getFrames()
                .doOnNext(frame -> {
                    if (session.getAgg().ttftMs == null && !frame.isDone() && frame.getFinishReason() == null) {
                        session.getAgg().ttftMs = (int) (System.currentTimeMillis() - session.getStartMs());
                    }
                    if (frame.getUsage() != null) {
                        session.getAgg().usage = frame.getUsage();
                    }
                    if (frame.isDone()) {
                        session.getAgg().completed = true;
                    } else {
                        // 旁路解析增量内容长度（估算兜底用，解析失败不影响透传）
                        try {
                            com.alibaba.fastjson2.JSONObject j = JsonUtil.fromJson(frame.getPayload(), com.alibaba.fastjson2.JSONObject.class);
                            com.alibaba.fastjson2.JSONArray ch = j == null ? null : j.getJSONArray("choices");
                            if (ch != null && !ch.isEmpty()) {
                                com.alibaba.fastjson2.JSONObject delta = ch.getJSONObject(0).getJSONObject("delta");
                                String content = delta == null ? null : delta.getString("content");
                                if (content != null) {
                                    session.getAgg().contentChars += content.length();
                                }
                            }
                        } catch (Exception ignore) {
                            // 旁路解析失败不影响透传
                        }
                    }
                })
                .doFinally(signal -> {
                    try {
                        if (signal == reactor.core.publisher.SignalType.CANCEL) {
                            session.getAgg().clientAborted = true;
                        }
                        // 取消传播：无论正常完成/错误/客户端断连，都终止上游订阅（防泄漏）
                        session.getUpstreamSubscription().dispose();
                        java.util.Map<String, Object> m =
                                finalizeStream(ctx, call, session, model, signal);
                        meta.set(m);
                        metaFuture.complete(m);
                    } catch (Throwable t) {
                        metaFuture.completeExceptionally(t);
                    } finally {
                        meterWindow.streamClosed();
                    }
                });
        return new StreamRun(monitored, meta, metaFuture);
    }

    private java.util.Map<String, Object> finalizeStream(PipelineContext ctx, PipelineCall call, FailoverEngine.StreamSession session,
                                                         Model model, reactor.core.publisher.SignalType signal) {
        FailoverEngine.UsageAgg agg = session.getAgg();
        boolean success = agg.completed;
        int status = success ? 200 : (agg.clientAborted ? 499 : 502);
        String gwCode = success ? null : (agg.clientAborted ? "client_aborted" : "stream_error");

        JSONObject usage = agg.usage;
        boolean estimated = false;
        int promptTokens;
        int completionTokens;
        int totalTokens;
        if (usage != null && usage.getIntValue("total_tokens") > 0) {
            promptTokens = usage.getIntValue("prompt_tokens");
            completionTokens = usage.getIntValue("completion_tokens");
            totalTokens = usage.getIntValue("total_tokens");
        } else if (props.getMetering().isEstimateFallback()) {
            estimated = true;
            promptTokens = estimatePrompt(call);
            completionTokens = Math.max(0, agg.contentChars / 4);
            totalTokens = promptTokens + completionTokens;
        } else {
            promptTokens = 0;
            completionTokens = 0;
            totalTokens = 0;
        }
        publishMetering(ctx, call, session.getAttempt(), model, status, gwCode, promptTokens, completionTokens,
                totalTokens, estimated, agg.ttftMs, (int) (System.currentTimeMillis() - session.getStartMs()),
                session.getAttempts());
        if (success && totalTokens > 0) {
            quotaRepository.record(ctx.getApp().getId(), totalTokens);
        }
        java.util.Map<String, Object> meta = new java.util.HashMap<>();
        meta.put("channel", session.getAttempt().getCandidate().channelCode());
        meta.put("retried", session.retried());
        meta.put("ttftMs", agg.ttftMs);
        meta.put("tokens", totalTokens);
        meta.put("estimated", estimated);
        meta.put("success", success);
        meta.put("traceId", ctx.getTraceId());
        return meta;
    }

    private void publishMetering(PipelineContext ctx, PipelineCall call, FailoverEngine.PlannedAttempt attempt, Model model,
                                 int status, String gwCode, int promptTokens, int completionTokens, int totalTokens,
                                 boolean estimated, Integer ttftMs, int latencyMs,
                                 java.util.List<FailoverEngine.Attempt> attempts) {
        BigDecimal cost = computeCost(model, promptTokens, completionTokens);
        UsageRecorded ev = UsageRecorded.builder()
                .traceId(ctx.getTraceId())
                .path(ctx.getPath())
                .appId(ctx.getApp().getId())
                .apiKeyId(ctx.getApiKeyId())
                .ownerMemberId(ctx.getOwnerMemberId() == null ? 0L : ctx.getOwnerMemberId())
                .clientIp(ctx.getClientIp())
                .alias(ctx.getAlias())
                .routeId(attempt.getCandidate().routeId())
                .routeSource(call.getRouteSource())
                .channelId(attempt.getCandidate().channelId())
                .upstreamModel(attempt.getModel().getModelName())
                .httpStatus(status)
                .gwCode(gwCode)
                .promptTokens(promptTokens)
                .completionTokens(completionTokens)
                .totalTokens(totalTokens)
                .estimated(estimated)
                .ttftMs(ttftMs)
                .latencyMs(latencyMs)
                .retried(Math.max(attempts.size() - 1, 0))
                .attemptsJson(toAttemptsJson(attempts))
                .summary(call.getSummary())
                .cost(cost)
                .callMode(call.getCallMode())
                .createdAt(LocalDateTime.now())
                .build();
        events.publishEvent(ev);
    }

    private BigDecimal computeCost(Model model, int promptTokens, int completionTokens) {
        if (model == null || model.getPriceIn() == null || model.getPriceOut() == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal in = model.getPriceIn().multiply(BigDecimal.valueOf(promptTokens))
                .divide(BigDecimal.valueOf(1_000_000), 6, RoundingMode.HALF_UP);
        BigDecimal out = model.getPriceOut().multiply(BigDecimal.valueOf(completionTokens))
                .divide(BigDecimal.valueOf(1_000_000), 6, RoundingMode.HALF_UP);
        return in.add(out).setScale(4, RoundingMode.HALF_UP);
    }

    private String toAttemptsJson(java.util.List<FailoverEngine.Attempt> attempts) {
        JSONArray arr = new JSONArray();
        for (FailoverEngine.Attempt a : attempts) {
            arr.add(attemptJson(a.channelCode(), a.gwCode(), a.costMs()));
        }
        return JsonUtil.toJson(arr);
    }

    /**
     * 失败行每跳尝试（与成功行同一形状：channel/code/costMs）；没有尝试时为空数组。
     */
    private String toUpstreamAttemptsJson(java.util.List<UpstreamAttempt> attempts) {
        JSONArray arr = new JSONArray();
        for (UpstreamAttempt a : attempts) {
            arr.add(attemptJson(a.channelCode(), a.outcome(), a.costMs()));
        }
        return JsonUtil.toJson(arr);
    }

    private JSONObject attemptJson(String channel, String code, int costMs) {
        return new JSONObject()
                .fluentPut("channel", channel)
                .fluentPut("code", code)
                .fluentPut("costMs", costMs);
    }

    private int estimatePrompt(PipelineCall call) {
        String s = call.getSummary();
        return Math.max(1, (s == null ? 128 : s.length()) / 4);
    }

    private int estimateCompletion(JSONObject body) {
        if (body == null) {
            return 0;
        }
        JSONArray choices = body.getJSONArray("choices");
        if (choices == null || choices.isEmpty()) {
            return 0;
        }
        JSONObject msg = choices.getJSONObject(0).getJSONObject("message");
        String content = msg == null ? "" : msg.getString("content");
        return Math.max(0, content == null ? 0 : content.length() / 4);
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

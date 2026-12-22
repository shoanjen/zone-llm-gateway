package com.zone.llmgateway.service.service;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Channel;
import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.domain.event.UsageRecorded;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import com.zone.llmgateway.domain.repository.QuotaUsageRepository;
import com.zone.llmgateway.domain.repository.RateLimitRepository;
import com.zone.llmgateway.domain.service.ConcurrencyLimiter;
import com.zone.llmgateway.domain.service.MeterWindow;
import com.zone.llmgateway.domain.service.RouteSelector;
import com.zone.llmgateway.domain.valueobject.ChannelView;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.domain.valueobject.UpstreamResult;
import com.zone.llmgateway.domain.valueobject.LimitSubject;
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.domain.valueobject.UpstreamAttempt;
import com.zone.llmgateway.service.manager.FailoverEngine;
import com.zone.llmgateway.service.request.DataPlaneFailureCmd;
import com.zone.llmgateway.service.request.PipelineCall;
import com.zone.llmgateway.service.service.impl.DataPlanePipelineServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.ApplicationEventPublisher;
import reactor.core.publisher.Sinks;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 网关管道应用服务（治理顺序/计量事件/成本快照/流式聚合）。
 */
class DataPlanePipelineServiceTest {

    private final RateLimitRepository rateLimiter = mock(RateLimitRepository.class);
    private final ConcurrencyLimiter concurrency = mock(ConcurrencyLimiter.class);
    private final QuotaUsageRepository quotaRepository = mock(QuotaUsageRepository.class);
    private final FailoverEngine engine = mock(FailoverEngine.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final GatewayProperties props = new GatewayProperties();
    private final com.zone.llmgateway.domain.gateway.BudgetGuard budgetGuard = mock(com.zone.llmgateway.domain.gateway.BudgetGuard.class);
    private final com.zone.llmgateway.domain.gateway.UsageSnapshotQuery usageSnapshot = mock(com.zone.llmgateway.domain.gateway.UsageSnapshotQuery.class);
    private final DataPlanePipelineService pipeline = new DataPlanePipelineServiceImpl(
            rateLimiter, concurrency, quotaRepository, engine,
            mock(GatewayConfigRepository.class), events, new MeterWindow(), props, budgetGuard, usageSnapshot);

    private static ChannelView channelInfo() {
        Channel ch = new Channel();
        ch.setId(1L);
        ch.setCode("mock-01");
        ch.setProvider("mock");
        return new ChannelView(ch, null, 1, new JSONObject());
    }

    /**
     * 断言 GatewayException 的 code，避免测试直接依赖异常类型细节。
     */
    private static void assertCode(Runnable r, String code) {
        try {
            r.run();
            throw new AssertionError("未抛出异常，期望 code=" + code);
        } catch (GatewayException e) {
            assertEquals(code, e.getErrorCode().code());
        }
    }

    private PipelineContext ctx() {
        App app = new App();
        app.setId(1L);
        app.setAppCode("it");
        app.setStatus(1);
        app.setQpmLimit(60);
        app.setConcurrencyLimit(10);
        app.setDailyTokenQuota(1_000_000L);
        return PipelineContext.builder().traceId("01T").app(app).alias("test-alias").startTimeMs(System.currentTimeMillis()).build();
    }

    private FailoverEngine.NonStreamOutcome outcome(JSONObject usage) {
        Model model = new Model();
        model.setModelName("mock-chat");
        model.setPriceIn(new BigDecimal("2"));
        model.setPriceOut(new BigDecimal("8"));
        var attempt = new FailoverEngine.PlannedAttempt(
                new RouteSelector.Candidate(100L, 1L, "mock-01", 1L, "mock-chat", 100, 100, false),
                channelInfo(), model);
        UpstreamResult result = UpstreamResult.builder().httpStatus(200)
                .body(new JSONObject().fluentPut("id", "ok")).usage(usage).build();
        return new FailoverEngine.NonStreamOutcome(result, attempt, List.of(
                new FailoverEngine.Attempt(1L, "mock-01", "http_500", 3),
                new FailoverEngine.Attempt(1L, "mock-01", "ok", 12)));
    }

    @Test
    void governance_shouldRejectInOrder() {
        PipelineContext ctx = ctx();
        when(rateLimiter.tryAcquireQpm(any(LimitSubject.class), eq(60))).thenReturn(false);
        assertCode(() -> pipeline.checkGovernance(ctx), "rate_limit_exceeded");
        Mockito.verify(concurrency, never()).tryAcquire(any(LimitSubject.class), anyInt());

        when(rateLimiter.tryAcquireQpm(any(LimitSubject.class), eq(60))).thenReturn(true);
        when(concurrency.tryAcquire(any(LimitSubject.class), eq(10))).thenReturn(false);
        assertCode(() -> pipeline.checkGovernance(ctx), "rate_limit_exceeded");

        when(concurrency.tryAcquire(any(LimitSubject.class), eq(10))).thenReturn(true);
        // 配额预检（规则在 App 实体，用量经仓储）：used=1,000,000 ≥ dailyQuota → daily 超限
        when(quotaRepository.usedOf(anyLong(), eq(QuotaUsageRepository.PERIOD_TYPE_DAY))).thenReturn(1_000_000L);
        assertCode(() -> pipeline.checkGovernance(ctx), "quota_exceeded");
        verify(concurrency).release(LimitSubject.app(1L));
        Mockito.verify(events, Mockito.never()).publishEvent(any());
    }

    @Test
    void runNonStream_shouldPublishMeteringAndRecordQuota() {
        PipelineContext ctx = ctx();
        JSONObject usage = new JSONObject()
                .fluentPut("prompt_tokens", 9).fluentPut("completion_tokens", 3).fluentPut("total_tokens", 12);
        when(engine.runNonStream(any(), eq("test-alias"), isNull(), isNull())).thenReturn(outcome(usage));

        DataPlanePipelineService.NonStreamResult r = pipeline.runNonStream(new PipelineCall(ctx, new JSONObject()));
        assertEquals("mock-01", r.channelCode());
        assertEquals(1, r.retried());
        org.mockito.ArgumentCaptor<UsageRecorded> cap = org.mockito.ArgumentCaptor.forClass(UsageRecorded.class);
        verify(events).publishEvent(cap.capture());
        UsageRecorded ev = cap.getValue();
        assertEquals(12, ev.getTotalTokens());
        assertEquals(1, ev.getRetried());
        assertEquals(BigDecimal.ZERO.setScale(4), ev.getCost()); // 价格 0 → 0.0000
        assertEquals("01T", ev.getTraceId());
        assertEquals("sync", ev.getCallMode());
        verify(quotaRepository).record(1L, 12);
    }

    @Test
    void runNonStream_missingUsage_shouldEstimateAndMark() {
        PipelineContext ctx = ctx();
        when(engine.runNonStream(any(), eq("test-alias"), isNull(), isNull())).thenReturn(outcome(null));
        PipelineCall call = new PipelineCall(ctx, new JSONObject());
        call.setSummary("hello world"); // 11 chars → prompt ≈ 2
        pipeline.runNonStream(call);
        org.mockito.ArgumentCaptor<UsageRecorded> cap = org.mockito.ArgumentCaptor.forClass(UsageRecorded.class);
        verify(events).publishEvent(cap.capture());
        assertTrue(cap.getValue().isEstimated());
        assertTrue(cap.getValue().getTotalTokens() > 0);
    }

    @Test
    void runStreamDetailed_shouldAggregateUsageAndMeta() throws Exception {
        PipelineContext ctx = ctx();
        JSONObject usage = new JSONObject()
                .fluentPut("prompt_tokens", 5).fluentPut("completion_tokens", 2).fluentPut("total_tokens", 7);
        FailoverEngine.NonStreamOutcome outcome = outcome(usage);
        // 构造 StreamSession：sink 推三帧（内容/usage/DONE）
        Sinks.Many<UpstreamFrame> sink = Sinks.many().unicast().onBackpressureBuffer();
        var attempt = outcome.getAttempt();
        FailoverEngine.StreamSession session = new FailoverEngine.StreamSession(
                sink.asFlux(), () -> {
        }, attempt, outcome.getAttempts(), System.currentTimeMillis() - 30);
        when(engine.runStream(any(), eq("test-alias"), anyInt(), isNull(), isNull())).thenReturn(session);

        PipelineCall call = new PipelineCall(ctx, new JSONObject());
        call.setCallMode("stream");
        DataPlanePipelineService.StreamRun run = pipeline.runStreamDetailed(call);
        run.frames().collectList().subscribe();
        sink.tryEmitNext(new UpstreamFrame("{\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}", false, null, null));
        sink.tryEmitNext(new UpstreamFrame("{\"choices\":[],\"usage\":{\"total_tokens\":7,\"prompt_tokens\":5,\"completion_tokens\":2}}", false, usage, null));
        sink.tryEmitNext(new UpstreamFrame(UpstreamFrame.DONE_PAYLOAD, true, null, null));
        sink.tryEmitComplete();

        var meta = run.metaFuture().get(2, TimeUnit.SECONDS);
        assertEquals("mock-01", meta.get("channel"));
        assertEquals(7, meta.get("tokens"));
        assertEquals(true, meta.get("success"));
        assertNotNull(meta.get("ttftMs"));
        verify(quotaRepository).record(1L, 7);
        org.mockito.ArgumentCaptor<UsageRecorded> cap = org.mockito.ArgumentCaptor.forClass(UsageRecorded.class);
        verify(events).publishEvent(cap.capture());
        assertEquals("stream", cap.getValue().getCallMode()); // 取自命令的显式模式，不靠 TTFT 推断
    }

    @Test
    void runStreamDetailed_midStreamError_shouldPublishStreamErrorLineWithoutQuota() throws Exception {
        PipelineContext ctx = ctx();
        FailoverEngine.NonStreamOutcome outcome = outcome(null);
        Sinks.Many<UpstreamFrame> sink = Sinks.many().unicast().onBackpressureBuffer();
        var attempt = outcome.getAttempt();
        FailoverEngine.StreamSession session = new FailoverEngine.StreamSession(
                sink.asFlux(), () -> {
        }, attempt, outcome.getAttempts(), System.currentTimeMillis() - 30);
        when(engine.runStream(any(), eq("test-alias"), anyInt(), isNull(), isNull())).thenReturn(session);

        PipelineCall call = new PipelineCall(ctx, new JSONObject());
        call.setCallMode("stream");
        DataPlanePipelineService.StreamRun run = pipeline.runStreamDetailed(call);
        run.frames().subscribe(frame -> {
        }, err -> {
        });
        sink.tryEmitNext(new UpstreamFrame("{\"choices\":[{\"delta\":{\"content\":\"你好世界，这是已生成的内容\"}}]}", false, null, null));
        sink.tryEmitError(new IllegalStateException("upstream reset"));

        var meta = run.metaFuture().get(2, TimeUnit.SECONDS);
        assertEquals(false, meta.get("success"));
        org.mockito.ArgumentCaptor<UsageRecorded> cap = org.mockito.ArgumentCaptor.forClass(UsageRecorded.class);
        verify(events).publishEvent(cap.capture());
        assertEquals(502, cap.getValue().getHttpStatus());
        assertEquals("stream_error", cap.getValue().getGwCode());
        assertEquals("stream", cap.getValue().getCallMode());
        verify(quotaRepository, never()).record(anyLong(), anyLong());
    }

    // ===== 批 3a D4：密钥级公平使用闸（以更严者拒、双槽对称、不设限零新增） =====

    private PipelineContext keyCtx(Integer qpm, Integer conc, Long daily) {
        App app = new App();
        app.setId(1L);
        app.setAppCode("it");
        app.setStatus(1);
        app.setQpmLimit(60);
        app.setConcurrencyLimit(10);
        return PipelineContext.builder().traceId("01K").app(app).alias("test-alias")
                .apiKeyId(9L).keyName("ci-bot").keyQpmLimit(qpm).keyConcurrencyLimit(conc).keyDailyTokenQuota(daily)
                .startTimeMs(System.currentTimeMillis()).build();
    }

    @Test
    void keyQpmTighterThanApp_shouldRejectWithKeyScopeMessage() {
        when(rateLimiter.tryAcquireQpm(LimitSubject.app(1L), 60)).thenReturn(true);
        when(concurrency.tryAcquire(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(rateLimiter.tryAcquireQpm(LimitSubject.key(9L), 5)).thenReturn(false);
        GatewayException e = assertThrows(GatewayException.class,
                () -> pipeline.checkGovernance(keyCtx(5, null, null)));
        assertEquals("rate_limit_exceeded", e.getErrorCode().code());
        assertTrue(e.getMessage().contains("key \"ci-bot\" qpm limit exceeded: 5/min"), e.getMessage());
        // 应用级并发槽已占——拒绝路径必须归还
        verify(concurrency).release(LimitSubject.app(1L));
    }

    @Test
    void keyConcurrency_shouldAcquireSecondSlotAndRejectOverLimit() {
        when(rateLimiter.tryAcquireQpm(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(concurrency.tryAcquire(LimitSubject.app(1L), 10)).thenReturn(true);
        when(concurrency.tryAcquire(LimitSubject.key(9L), 2)).thenReturn(false);
        GatewayException e = assertThrows(GatewayException.class,
                () -> pipeline.checkGovernance(keyCtx(null, 2, null)));
        assertTrue(e.getMessage().contains("key \"ci-bot\" concurrency limit exceeded: 2"), e.getMessage());
        verify(concurrency).release(LimitSubject.app(1L));
    }

    @Test
    void keyDailyTokens_overQuota_should403QuotaExceeded() {
        when(rateLimiter.tryAcquireQpm(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(concurrency.tryAcquire(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(usageSnapshot.dayTokensForKey(9L)).thenReturn(520000L);
        GatewayException e = assertThrows(GatewayException.class,
                () -> pipeline.checkGovernance(keyCtx(null, null, 500000L)));
        assertEquals("quota_exceeded", e.getErrorCode().code());
        assertTrue(e.getMessage().contains("key \"ci-bot\" daily token quota used=520000 limit=500000"), e.getMessage());
    }

    @Test
    void keyWithoutLimits_shouldIssueNoKeyScopedCalls() {
        when(rateLimiter.tryAcquireQpm(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(concurrency.tryAcquire(any(LimitSubject.class), anyInt())).thenReturn(true);
        pipeline.checkGovernance(keyCtx(null, null, null));
        verify(rateLimiter, never()).tryAcquireQpm(eq(LimitSubject.key(9L)), anyInt());
        verify(concurrency, never()).tryAcquire(eq(LimitSubject.key(9L)), anyInt());
        verify(usageSnapshot, never()).dayTokensForKey(anyLong());
        pipeline.releaseConcurrency(keyCtx(null, null, null));
        verify(concurrency, never()).release(LimitSubject.key(9L));
    }

    @Test
    void release_shouldSymmetricallyReleaseAcquiredKeySlots() {
        PipelineContext c = keyCtx(null, 2, null);
        when(rateLimiter.tryAcquireQpm(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(concurrency.tryAcquire(any(LimitSubject.class), anyInt())).thenReturn(true);
        pipeline.checkGovernance(c);
        pipeline.releaseConcurrency(c);
        verify(concurrency).release(LimitSubject.app(1L));
        verify(concurrency).release(LimitSubject.key(9L));
    }

        // ===== 批 3a D5：预算硬停闸 =====

    @Test
    void budgetHardStop_appLayer_shouldRejectWithBudgetCode() {
        when(rateLimiter.tryAcquireQpm(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(concurrency.tryAcquire(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(budgetGuard.blockingFor(any(App.class))).thenReturn(new com.zone.llmgateway.domain.valueobject.BudgetDecision(
                "APP", "it", new BigDecimal("120"), new BigDecimal("100")));
        GatewayException e = assertThrows(GatewayException.class, () -> pipeline.checkGovernance(ctx()));
        assertEquals("budget_exceeded", e.getErrorCode().code());
        assertEquals(403, e.getErrorCode().httpStatus());
        assertTrue(e.getMessage().contains("app \"it\" monthly budget exceeded: ¥120.00/¥100.00"), e.getMessage());
        verify(concurrency).release(LimitSubject.app(1L));
    }

    @Test
    void budgetHardStop_teamLayer_messageNamesLayerViaApp() {
        when(rateLimiter.tryAcquireQpm(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(concurrency.tryAcquire(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(budgetGuard.blockingFor(any(App.class))).thenReturn(new com.zone.llmgateway.domain.valueobject.BudgetDecision(
                "TEAM", "infra", new BigDecimal("980"), new BigDecimal("900")));
        GatewayException e = assertThrows(GatewayException.class, () -> pipeline.checkGovernance(ctx()));
        assertTrue(e.getMessage().contains("team \"infra\"") && e.getMessage().contains("(via app \"it\")"), e.getMessage());
    }

    @Test
    void budgetNotSet_shouldPassThroughWithSingleGuardCall() {
        when(rateLimiter.tryAcquireQpm(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(concurrency.tryAcquire(any(LimitSubject.class), anyInt())).thenReturn(true);
        when(budgetGuard.blockingFor(any(App.class))).thenReturn(null);
        pipeline.checkGovernance(ctx());
        verify(budgetGuard, Mockito.times(1)).blockingFor(any(App.class));
        verify(concurrency, never()).release(any(LimitSubject.class));
    }

        // ===== 批 3a 归因快照：事件携带密钥归属成员（移交/停用不改历史） =====

    @Test
    void recordFailure_shouldCarryOwnerMemberSnapshotFromContext() {
        App app = new App();
        app.setId(1L);
        app.setAppCode("it");
        app.setStatus(1);
        PipelineContext c = PipelineContext.builder().traceId("01T").app(app).alias("test-alias")
                .apiKeyId(9L).ownerMemberId(7L).startTimeMs(System.currentTimeMillis()).build();
        GatewayException failure = new GatewayException(GatewayErrorCode.RATE_LIMITED, "x");
        pipeline.recordFailure(new DataPlaneFailureCmd(c, "/v1/chat/completions", "10.0.0.1",
                "test-alias", failure, false, null, 5));
        org.mockito.ArgumentCaptor<UsageRecorded> cap = org.mockito.ArgumentCaptor.forClass(UsageRecorded.class);
        verify(events).publishEvent(cap.capture());
        assertEquals(7L, cap.getValue().getOwnerMemberId());
        assertEquals(9L, cap.getValue().getApiKeyId());
    }

    @Test
    void recordFailure_authFailure_shouldDefaultOwnerMemberZero() {
        GatewayException failure = new GatewayException(GatewayErrorCode.INVALID_API_KEY, "no key", "01AUTH2");
        pipeline.recordFailure(new DataPlaneFailureCmd(null, "/v1/chat/completions", "10.0.0.9",
                "m", failure, false, null, 0));
        org.mockito.ArgumentCaptor<UsageRecorded> cap = org.mockito.ArgumentCaptor.forClass(UsageRecorded.class);
        verify(events).publishEvent(cap.capture());
        assertEquals(0L, cap.getValue().getOwnerMemberId());
    }

    // ===== 失败访问行：零 token / 零成本 / 不累加配额，逐跳尝试随行 =====

    @Test
    void recordFailure_exhausted_shouldPublishZeroTokenLineWithAttempts() {
        GatewayException failure = new GatewayException(GatewayErrorCode.ALL_CHANNELS_FAILED, "x").withAttempts(List.of(
                new UpstreamAttempt(1L, "mock-01", "http_500", 3),
                new UpstreamAttempt(2L, "mock-02", "http_502", 4)));
        pipeline.recordFailure(new DataPlaneFailureCmd(ctx(), "/v1/chat/completions", "10.0.0.1",
                "test-alias", failure, true, "摘要", 88));
        org.mockito.ArgumentCaptor<UsageRecorded> cap = org.mockito.ArgumentCaptor.forClass(UsageRecorded.class);
        verify(events).publishEvent(cap.capture());
        UsageRecorded ev = cap.getValue();
        assertEquals(502, ev.getHttpStatus());
        assertEquals("all_channels_failed", ev.getGwCode());
        assertEquals(0, ev.getTotalTokens());
        assertEquals(BigDecimal.ZERO, ev.getCost());
        assertEquals("stream", ev.getCallMode());
        assertEquals(1, ev.getRetried());
        assertTrue(ev.getAttemptsJson().contains("http_502"));
        assertEquals(1L, ev.getAppId());
        assertEquals("摘要", ev.getSummary());
        assertEquals("test-alias", ev.getAlias());
        assertEquals("01T", ev.getTraceId());
        assertEquals("/v1/chat/completions", ev.getPath());
        assertEquals(88, ev.getLatencyMs());
        verify(quotaRepository, never()).record(anyLong(), anyLong());
    }

    @Test
    void recordFailure_authFailure_shouldOmitAppAndUseFailureTraceId() {
        GatewayException failure = new GatewayException(GatewayErrorCode.INVALID_API_KEY, "Invalid API key provided", "01AUTH");
        pipeline.recordFailure(new DataPlaneFailureCmd(null, "/v1/chat/completions", "10.0.0.9",
                "glm-4-flash", failure, false, null, 0));
        org.mockito.ArgumentCaptor<UsageRecorded> cap = org.mockito.ArgumentCaptor.forClass(UsageRecorded.class);
        verify(events).publishEvent(cap.capture());
        UsageRecorded ev = cap.getValue();
        assertEquals("01AUTH", ev.getTraceId());
        assertNull(ev.getAppId());
        assertNull(ev.getApiKeyId());
        assertEquals("10.0.0.9", ev.getClientIp());
        assertEquals(401, ev.getHttpStatus());
        assertEquals("invalid_api_key", ev.getGwCode());
        assertEquals("sync", ev.getCallMode());
        assertEquals("[]", ev.getAttemptsJson());
        verify(quotaRepository, never()).record(anyLong(), anyLong());
    }

    @Test
    void recordFailure_missingModelOrOtherFailure_shouldUseEmptyAliasAndInternalError() {
        pipeline.recordFailure(new DataPlaneFailureCmd(null, "/v1/chat/completions", "10.0.0.9",
                null, new IllegalStateException("boom"), false, null, 5));
        org.mockito.ArgumentCaptor<UsageRecorded> cap = org.mockito.ArgumentCaptor.forClass(UsageRecorded.class);
        verify(events).publishEvent(cap.capture());
        assertEquals("", cap.getValue().getAlias());
        assertEquals(500, cap.getValue().getHttpStatus());
        assertEquals("internal_error", cap.getValue().getGwCode());
        assertEquals("", cap.getValue().getTraceId()); // 无上下文且异常不带 traceId → 空串

        pipeline.recordFailure(new DataPlaneFailureCmd(null, "/v1/chat/completions", "10.0.0.9",
                "x".repeat(100), new IllegalStateException("boom"), false, null, 5));
        verify(events, times(2)).publishEvent(cap.capture());
        assertEquals(64, cap.getValue().getAlias().length());
    }

    @Test
    void cost_shouldUsePriceSnapshot() throws Exception {
        PipelineContext ctx = ctx();
        Model model = new Model();
        model.setModelName("deepseek-chat");
        model.setPriceIn(new BigDecimal("2"));
        model.setPriceOut(new BigDecimal("8"));
        var method = DataPlanePipelineServiceImpl.class.getDeclaredMethod("computeCost", Model.class, int.class, int.class);
        method.setAccessible(true);
        BigDecimal cost = (BigDecimal) method.invoke(pipeline, model, 1_000_000, 250_000);
        assertEquals(new BigDecimal("4.0000"), cost); // 2 + 8×0.25
    }
}

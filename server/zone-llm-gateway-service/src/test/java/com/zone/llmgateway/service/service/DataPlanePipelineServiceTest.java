package com.zone.llmgateway.service.service;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.common.config.GatewayProperties;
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
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.service.manager.FailoverEngine;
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
    private final DataPlanePipelineService pipeline = new DataPlanePipelineServiceImpl(
            rateLimiter, concurrency, quotaRepository, engine,
            mock(GatewayConfigRepository.class), events, new MeterWindow(), props);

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
        when(rateLimiter.tryAcquireQpm(anyLong(), eq(60))).thenReturn(false);
        assertCode(() -> pipeline.checkGovernance(ctx), "rate_limit_exceeded");
        Mockito.verify(concurrency, never()).tryAcquire(anyLong(), anyInt());

        when(rateLimiter.tryAcquireQpm(anyLong(), eq(60))).thenReturn(true);
        when(concurrency.tryAcquire(anyLong(), eq(10))).thenReturn(false);
        assertCode(() -> pipeline.checkGovernance(ctx), "rate_limit_exceeded");

        when(concurrency.tryAcquire(anyLong(), eq(10))).thenReturn(true);
        // 配额预检（规则在 App 实体，用量经仓储）：used=1,000,000 ≥ dailyQuota → daily 超限
        when(quotaRepository.usedOf(anyLong(), eq(QuotaUsageRepository.PERIOD_TYPE_DAY))).thenReturn(1_000_000L);
        assertCode(() -> pipeline.checkGovernance(ctx), "quota_exceeded");
        verify(concurrency).release(1L);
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

        DataPlanePipelineService.StreamRun run = pipeline.runStreamDetailed(new PipelineCall(ctx, new JSONObject()));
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

package com.zone.llmgateway.service.service;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.domain.valueobject.UpstreamAttempt;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.service.request.DataPlaneChatCmd;
import com.zone.llmgateway.service.request.DataPlaneFailureCmd;
import com.zone.llmgateway.service.request.PipelineCall;
import com.zone.llmgateway.service.service.impl.DataPlaneChatAppServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 数据面 chat 用例：失败出口补发访问行、流式响应头在首帧就绪后提交、断开后退出并归还并发槽。
 */
class DataPlaneChatAppServiceTest {

    private final DataPlaneAuthService authService = mock(DataPlaneAuthService.class);
    private final DataPlanePipelineService pipeline = mock(DataPlanePipelineService.class);
    private final DataPlaneChatAppService app = new DataPlaneChatAppServiceImpl(authService, pipeline, new GatewayProperties());

    /**
     * 记录调用顺序的 sink。
     */
    private static final class RecordingSink implements DataPlaneStreamSink {
        final List<String> calls = new ArrayList<>();
        boolean acceptFrames = true;
        boolean broken;
        RuntimeException openFailure;

        @Override
        public void open(String traceId) {
            if (openFailure != null) {
                throw openFailure;
            }
            calls.add("open:" + traceId);
        }

        @Override
        public boolean onFrame(String payload) {
            calls.add("frame:" + payload);
            return acceptFrames;
        }

        @Override
        public void onError(String errorJson) {
            calls.add("error");
        }

        @Override
        public boolean isBroken() {
            return broken;
        }

        @Override
        public void close() {
            calls.add("close");
        }
    }

    private static PipelineContext ctx() {
        App app = new App();
        app.setId(1L);
        app.setAppCode("it");
        app.setStatus(1);
        return PipelineContext.builder().traceId("01T").app(app).apiKeyId(7L).clientIp("10.0.0.1")
                .alias("test-alias").path("/v1/chat/completions")
                .startTimeMs(System.currentTimeMillis() - 20).build();
    }

    private static DataPlaneChatCmd cmd() {
        return new DataPlaneChatCmd("Bearer sk-llm-x", "10.0.0.1", "/v1/chat/completions");
    }

    private static JSONObject body(boolean stream) {
        return new JSONObject()
                .fluentPut("model", "test-alias")
                .fluentPut("messages", new JSONArray().fluentAdd(new JSONObject()
                        .fluentPut("role", "user").fluentPut("content", "hi")))
                .fluentPut("stream", stream);
    }

    private static GatewayException unauthorized() {
        return new GatewayException(GatewayErrorCode.INVALID_API_KEY, "Invalid API key provided", "01T");
    }

    /**
     * 运行并断言抛出的 GatewayException 带指定错误码。
     */
    private static GatewayException assertCode(Runnable action, String code) {
        GatewayException e = assertThrows(GatewayException.class, action::run);
        assertEquals(code, e.getErrorCode().code());
        return e;
    }

    private DataPlaneFailureCmd recordedFailure() {
        ArgumentCaptor<DataPlaneFailureCmd> cap = ArgumentCaptor.forClass(DataPlaneFailureCmd.class);
        verify(pipeline).recordFailure(cap.capture());
        return cap.getValue();
    }

    // ===== 非流式失败出口 =====

    @Test
    void chatOnce_authFailure_shouldRecordFailureWithoutContextAndRethrow() {
        when(authService.authenticate(any())).thenThrow(unauthorized());
        assertCode(() -> app.chatOnce(cmd(), body(false)), "invalid_api_key");
        DataPlaneFailureCmd failure = recordedFailure();
        assertNull(failure.ctx());
        assertEquals("test-alias", failure.requestedModel());
        assertEquals("10.0.0.1", failure.clientIp());
        assertFalse(failure.stream());
        verify(pipeline, never()).checkGovernance(any());
        verify(pipeline, never()).releaseConcurrency(any());
    }

    @Test
    void chatOnce_missingModelAndAuthFailure_shouldRecordNullModel() {
        when(authService.authenticate(any())).thenThrow(unauthorized());
        JSONObject body = new JSONObject().fluentPut("messages", new JSONArray());
        assertThrows(GatewayException.class, () -> app.chatOnce(cmd(), body));
        assertNull(recordedFailure().requestedModel());
    }

    @Test
    void chatOnce_governanceReject_shouldRecordFailureWithSummary() {
        PipelineContext ctx = ctx();
        when(authService.authenticate(any())).thenReturn(ctx);
        doThrow(new GatewayException(GatewayErrorCode.RATE_LIMITED, "rate limit exceeded"))
                .when(pipeline).checkGovernance(any());
        assertCode(() -> app.chatOnce(cmd(), body(false)), "rate_limit_exceeded");
        DataPlaneFailureCmd failure = recordedFailure();
        assertSame(ctx, failure.ctx());
        assertNotNull(failure.summary()); // 摘要开关缺省开
        assertFalse(failure.stream());
        // 治理被拒时未持有并发槽（配额预检失败由管道内部归还），不得归还
        verify(pipeline, never()).releaseConcurrency(any());
        verify(pipeline, never()).runNonStream(any());
    }

    @Test
    void chatOnce_exhausted_shouldRecordFailureAndRethrow() {
        when(authService.authenticate(any())).thenReturn(ctx());
        GatewayException exhausted = new GatewayException(GatewayErrorCode.ALL_CHANNELS_FAILED, "x")
                .withAttempts(List.of(new UpstreamAttempt(1L, "mock-a", "http_500", 3)));
        when(pipeline.runNonStream(any())).thenAnswer(inv -> {
            // 容灾引擎每跳都会就地改写请求体的 model 为上游模型名（FailoverEngine.buildCall 作用于 call.body()）
            ((PipelineCall) inv.getArgument(0)).body().put("model", "mock-chat-a");
            throw exhausted;
        });
        JSONObject body = body(false);
        GatewayException thrown = assertCode(() -> app.chatOnce(cmd(), body), "all_channels_failed");
        assertEquals("mock-chat-a", body.getString("model"), "前置：请求体确已被改写");
        assertSame(exhausted, thrown);
        DataPlaneFailureCmd failure = recordedFailure();
        assertSame(exhausted, failure.failure());
        assertEquals("test-alias", failure.requestedModel(), "失败行记调用方请求的别名，而不是被改写后的上游模型名");
        assertEquals("/v1/chat/completions", failure.path());
        assertTrue(failure.latencyMs() >= 0);
        verify(pipeline).releaseConcurrency(any());
    }

    @Test
    void chatOnce_success_shouldNotRecordFailure() {
        when(authService.authenticate(any())).thenReturn(ctx());
        when(pipeline.runNonStream(any())).thenReturn(
                new DataPlanePipelineService.NonStreamResult(new JSONObject(), "mock-b", "2", 1, "01T"));
        DataPlaneChatAppService.NonStreamChatResult result = app.chatOnce(cmd(), body(false));
        assertEquals("mock-b", result.channelCode());
        verify(pipeline, never()).recordFailure(any());
        verify(pipeline).releaseConcurrency(any());
    }

    @Test
    void chatOnce_recordFailureThrows_shouldStillRethrowOriginalFailure() {
        when(authService.authenticate(any())).thenReturn(ctx());
        GatewayException exhausted = new GatewayException(GatewayErrorCode.ALL_CHANNELS_FAILED, "x");
        when(pipeline.runNonStream(any())).thenThrow(exhausted);
        doThrow(new IllegalStateException("recorder down")).when(pipeline).recordFailure(any());
        GatewayException thrown = assertCode(() -> app.chatOnce(cmd(), body(false)), "all_channels_failed");
        assertSame(exhausted, thrown, "失败行记录出错不得掩盖或替换原始失败");
        verify(pipeline).releaseConcurrency(any());
    }

    // ===== 流式：首帧前失败以状态码抛出，sink 不被触碰 =====

    @Test
    void chatStreaming_authFailure_shouldNeverOpenSink() {
        when(authService.authenticate(any())).thenThrow(unauthorized());
        RecordingSink sink = new RecordingSink();
        assertThrows(GatewayException.class, () -> app.chatStreaming(cmd(), body(true), sink));
        assertEquals(List.of(), sink.calls);
        DataPlaneFailureCmd failure = recordedFailure();
        assertTrue(failure.stream());
        assertNull(failure.ctx());
        verify(pipeline, never()).releaseConcurrency(any());
    }

    @Test
    void chatStreaming_governanceReject_shouldRecordStreamFailureAndNeverOpen() {
        PipelineContext ctx = ctx();
        when(authService.authenticate(any())).thenReturn(ctx);
        doThrow(new GatewayException(GatewayErrorCode.QUOTA_EXCEEDED, "quota exhausted"))
                .when(pipeline).checkGovernance(any());
        RecordingSink sink = new RecordingSink();
        assertCode(() -> app.chatStreaming(cmd(), body(true), sink), "quota_exceeded");
        assertEquals(List.of(), sink.calls);
        assertSame(ctx, recordedFailure().ctx());
        verify(pipeline, never()).releaseConcurrency(any());
        verify(pipeline, never()).runStream(any());
    }

    @Test
    void chatStreaming_preFirstFrameFailure_shouldNeverOpenSinkAndRelease() {
        when(authService.authenticate(any())).thenReturn(ctx());
        when(pipeline.runStream(any())).thenThrow(
                new GatewayException(GatewayErrorCode.ALL_RATE_LIMITED, "exhausted"));
        RecordingSink sink = new RecordingSink();
        assertCode(() -> app.chatStreaming(cmd(), body(true), sink), "all_channels_rate_limited");
        assertEquals(List.of(), sink.calls);
        recordedFailure();
        verify(pipeline).releaseConcurrency(any());
    }

    @Test
    void chatStreaming_openFails_shouldCancelPreparedUpstreamWithExactlyOneLineAndRelease() {
        when(authService.authenticate(any())).thenReturn(ctx());
        AtomicBoolean cancelled = new AtomicBoolean(false);
        // 访问行计数：管道在订阅被取消时记一条（真实管道的 doFinally→finalizeStream，client_aborted）；
        // 应用层补发的失败行计同一条流水
        AtomicInteger lines = new AtomicInteger();
        when(pipeline.runStream(any())).thenReturn(
                Flux.<UpstreamFrame>never().doOnCancel(() -> {
                    cancelled.set(true);
                    lines.incrementAndGet();
                }));
        doAnswer(inv -> {
            lines.incrementAndGet();
            return null;
        }).when(pipeline).recordFailure(any());
        RecordingSink sink = new RecordingSink();
        sink.openFailure = new IllegalStateException("writer unavailable");
        assertCode(() -> app.chatStreaming(cmd(), body(true), sink), "internal_error");
        assertTrue(cancelled.get(), "响应头未提交应作废已就绪的上游");
        assertEquals(1, lines.get(), "每次请求恰好一条访问行：上游被取消时管道已记，应用层不再补第二条");
        verify(pipeline).releaseConcurrency(any());
    }

    // ===== 流式：首帧就绪后打开、泵帧、收尾 =====

    @Test
    void chatStreaming_success_shouldOpenBeforeFramesAndCloseAfterDone() {
        when(authService.authenticate(any())).thenReturn(ctx());
        // 与生产一致：首帧在 runStream 返回前已到达并缓冲，订阅时同步送达；上游完成后由引擎终止会话流
        reactor.core.publisher.Sinks.Many<UpstreamFrame> upstream = reactor.core.publisher.Sinks.many().unicast().onBackpressureBuffer();
        upstream.tryEmitNext(new UpstreamFrame("a", false, null, null));
        upstream.tryEmitNext(new UpstreamFrame("[DONE]", true, null, null));
        upstream.tryEmitComplete();
        when(pipeline.runStream(any())).thenReturn(upstream.asFlux());
        RecordingSink sink = new RecordingSink();
        app.chatStreaming(cmd(), body(true), sink);
        assertEquals(List.of("open:01T", "frame:a", "frame:[DONE]", "close"), sink.calls);
        verify(pipeline, never()).recordFailure(any());
        verify(pipeline).releaseConcurrency(any());
    }

    @Test
    void chatStreaming_clientDisconnect_shouldCancelUpstreamAndRelease() {
        when(authService.authenticate(any())).thenReturn(ctx());
        AtomicBoolean cancelled = new AtomicBoolean(false);
        when(pipeline.runStream(any())).thenReturn(Flux.just(
                new UpstreamFrame("a", false, null, null),
                new UpstreamFrame("b", false, null, null)).doOnCancel(() -> cancelled.set(true)));
        RecordingSink sink = new RecordingSink();
        sink.acceptFrames = false;
        // 改动前循环不会退出，这里用超时把「挂住」变成明确的失败
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> app.chatStreaming(cmd(), body(true), sink));
        assertEquals(List.of("open:01T", "frame:a", "close"), sink.calls);
        assertTrue(cancelled.get(), "写出失败应取消上游");
        verify(pipeline).releaseConcurrency(any());
    }

    @Test
    void chatStreaming_clientGoneBetweenFrames_shouldCancelUpstreamAndExit() {
        when(authService.authenticate(any())).thenReturn(ctx());
        AtomicBoolean cancelled = new AtomicBoolean(false);
        when(pipeline.runStream(any())).thenReturn(Flux.concat(
                Flux.just(new UpstreamFrame("a", false, null, null)), Flux.<UpstreamFrame>never())
                .doOnCancel(() -> cancelled.set(true)));
        RecordingSink sink = new RecordingSink();
        sink.broken = true; // 帧间探测到客户端已断
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> app.chatStreaming(cmd(), body(true), sink));
        assertEquals(List.of("open:01T", "frame:a", "close"), sink.calls);
        assertTrue(cancelled.get(), "探测到断连应取消上游");
        verify(pipeline).releaseConcurrency(any());
    }

    @Test
    void chatStreaming_midStreamError_shouldEmitErrorEventAndClose() {
        when(authService.authenticate(any())).thenReturn(ctx());
        when(pipeline.runStream(any())).thenReturn(Flux.error(new IllegalStateException("boom")));
        RecordingSink sink = new RecordingSink();
        app.chatStreaming(cmd(), body(true), sink);
        assertEquals(List.of("open:01T", "error", "close"), sink.calls);
        verify(pipeline).releaseConcurrency(any());
    }
}

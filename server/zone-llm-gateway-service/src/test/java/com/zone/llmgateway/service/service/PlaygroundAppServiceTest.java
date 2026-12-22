package com.zone.llmgateway.service.service;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import com.zone.llmgateway.domain.valueobject.ConfigSnapshot;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.service.request.PlaygroundChatReq;
import com.zone.llmgateway.service.service.impl.PlaygroundAppServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Playground 流式用例：上游完成、出错、客户端断开三种结束各归还一次并发槽。
 */
class PlaygroundAppServiceTest {

    private final DataPlanePipelineService pipeline = mock(DataPlanePipelineService.class);
    private final GatewayConfigRepository config = mock(GatewayConfigRepository.class);
    private final PlaygroundAppService playground = new PlaygroundAppServiceImpl(pipeline, config, mock(com.zone.llmgateway.domain.gateway.UsageSnapshotQuery.class));

    @BeforeEach
    void seedPlaygroundApp() {
        App app = new App();
        app.setId(9L);
        app.setAppCode("playground");
        app.setStatus(1);
        when(config.snapshot()).thenReturn(new ConfigSnapshot(
                Map.of(), Map.of(), Map.of(), Map.of(), Map.of(9L, app), Map.of(), List.of()));
    }

    private static PlaygroundChatReq req() {
        PlaygroundChatReq req = new PlaygroundChatReq();
        req.setModel("test-alias");
        req.setStream(true);
        req.setMessages(new JSONArray().fluentAdd(new JSONObject()
                .fluentPut("role", "user").fluentPut("content", "hi")));
        return req;
    }

    private static UpstreamFrame delta(String s) {
        return new UpstreamFrame(s, false, null, null);
    }

    private static DataPlanePipelineService.StreamRun streamRun(Flux<UpstreamFrame> frames) {
        return new DataPlanePipelineService.StreamRun(
                frames, new AtomicReference<>(Map.of()), new CompletableFuture<>());
    }

    @Test
    void chatStreaming_clientDisconnect_shouldReleaseConcurrencyOnce() {
        // 首帧后上游仍在生成，客户端此时断开
        when(pipeline.runStreamDetailed(any())).thenReturn(streamRun(
                Flux.concat(Flux.just(delta("a")), Flux.<UpstreamFrame>never())));
        PlaygroundStreamSink sink = mock(PlaygroundStreamSink.class);
        doThrow(new UncheckedIOException(new IOException("closed"))).when(sink).onFrame(any());

        playground.chatStreaming(req(), sink);

        verify(pipeline, timeout(2000).times(1)).releaseConcurrency(any());
    }

    @Test
    void chatStreaming_completed_shouldReleaseConcurrencyExactlyOnce() {
        CompletableFuture<Map<String, Object>> meta = new CompletableFuture<>();
        meta.complete(Map.of("channel", "mock-b"));
        when(pipeline.runStreamDetailed(any())).thenReturn(new DataPlanePipelineService.StreamRun(
                Flux.just(delta("a"), new UpstreamFrame("[DONE]", true, null, null)),
                new AtomicReference<>(Map.of()), meta));
        PlaygroundStreamSink sink = mock(PlaygroundStreamSink.class);

        playground.chatStreaming(req(), sink);

        verify(pipeline, after(800).times(1)).releaseConcurrency(any());
        verify(sink, timeout(2000)).onComplete();
    }

    @Test
    void chatStreaming_upstreamError_shouldReleaseConcurrencyOnce() {
        when(pipeline.runStreamDetailed(any())).thenReturn(streamRun(
                Flux.concat(Flux.just(delta("a")), Flux.<UpstreamFrame>error(new IllegalStateException("upstream reset")))));
        PlaygroundStreamSink sink = mock(PlaygroundStreamSink.class);

        playground.chatStreaming(req(), sink);

        verify(pipeline, timeout(2000).times(1)).releaseConcurrency(any());
        verify(sink, timeout(2000)).onComplete();
    }

    @Test
    void chatStreaming_governanceReject_shouldRethrowWithoutEventOrRelease() {
        // 既有契约：治理被拒在开流前抛出，由全局 advice 转成 ZoneResult 错误给页面；此刻未持有并发槽，不归还
        doThrow(new GatewayException(GatewayErrorCode.QUOTA_EXCEEDED, "quota exhausted"))
                .when(pipeline).checkGovernance(any());
        PlaygroundStreamSink sink = mock(PlaygroundStreamSink.class);

        GatewayException e = assertThrows(GatewayException.class, () -> playground.chatStreaming(req(), sink));
        assertEquals("quota_exceeded", e.getErrorCode().code());
        verify(pipeline, never()).releaseConcurrency(any());
        verify(pipeline, never()).runStreamDetailed(any());
        verify(sink, never()).onEvent(any());
        verify(sink, never()).onComplete();
    }
}

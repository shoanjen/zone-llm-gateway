package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.service.PlaygroundStreamSink;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.UncheckedIOException;

/**
 * Playground 流式交付的 SseEmitter 适配（SSE 桥接归 web 层，事件时序归应用层）。
 * send 失败（客户端断连）折为 UncheckedIOException 抛回应用层，由其 dispose/释放逻辑兜底。
 */
final class PlaygroundSseSink implements PlaygroundStreamSink {

    private final SseEmitter emitter;

    PlaygroundSseSink(SseEmitter emitter) {
        this.emitter = emitter;
    }

    @Override
    public void onFrame(String payload) {
        send(SseEmitter.event().data(payload));
    }

    @Override
    public void onEvent(PlaygroundStreamSink.SinkEvent event) {
        send(SseEmitter.event().name(event.name()).data(event.payload()));
    }

    @Override
    public void onComplete() {
        emitter.complete();
    }

    private void send(SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (java.io.IOException e) {
            throw new UncheckedIOException("SSE 客户端不可达", e);
        }
    }
}

package com.zone.llmgateway.service.service;

/**
 * Playground 流式交付 SPI：应用层拥有订阅接线与事件时序，接入层以 SseEmitter 等原语实现（应用层不依赖 spring-webmvc）。
 */
public interface PlaygroundStreamSink {

    /**
     * data 事件帧（上游增量 payload / [DONE] 哨兵）。
     *
     * @param payload SSE data 负载
     */
    void onFrame(String payload);

    /**
     * 命名事件（error / meta），事件对象见 {@link SinkEvent}。
     *
     * @param event 命名事件（事件名 + JSON 载荷）
     */
    void onEvent(SinkEvent event);

    /**
     * 结束当前流（web 侧 emitter.complete()）。
     */
    void onComplete();

    /**
     * 命名事件载荷（入参对象化：事件名 + JSON 串）。
     *
     * @param name    事件名（error/meta）
     * @param payload 事件 JSON 载荷
     */
    record SinkEvent(String name, String payload) {
    }
}

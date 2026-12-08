package com.zone.llmgateway.service.service;

/**
 * 数据面流式交付 SPI：应用层拥有订阅接线、断连轮询、错误处置与事件时序；
 * 接入层以 PrintWriter 原语实现（OpenAI 字节契约——data: 行格式——在接入层写出）。
 */
public interface DataPlaneStreamSink {

    /**
     * 会话就绪回调（认证通过后、治理前）：traceId 供接入层写 X-Gw-Trace-Id 响应头。
     *
     * @param traceId 业务追踪号（ULID）
     */
    void onReady(String traceId);

    /**
     * data 帧写出：payload 原样（含 [DONE] 哨兵），接入层包装 data: 行并 flush。
     *
     * @param payload SSE data 负载（原样透传）
     * @return false = 客户端断连（应用层应取消上游）
     */
    boolean onFrame(String payload);

    /**
     * 错误事件写出：完整 wire JSON（{"error":{...}} 形状由应用层组装）。
     *
     * @param errorJson OpenAI 风格错误体
     */
    void onError(String errorJson);

    /**
     * 客户端断连探测（接入层 writer.checkError）。
     *
     * @return true = 底层流已断连
     */
    boolean isBroken();

    /**
     * 关闭底层流（幂等；接入层负责一次性语义）。
     */
    void close();
}

package com.zone.llmgateway.service.service;

/**
 * 数据面流式交付 SPI：应用层拥有订阅接线、断连轮询、错误处置与事件时序；
 * 接入层以 PrintWriter 原语实现（OpenAI 字节契约——data: 行格式——在接入层写出）。
 */
public interface DataPlaneStreamSink {

    /**
     * 首帧就绪后调用一次：接入层此时提交响应头并写 X-Gw-Trace-Id。
     *
     * @param traceId 业务追踪号（ULID）
     */
    void open(String traceId);

    /**
     * data 帧写出：payload 原样（含 [DONE] 哨兵），接入层包装 data: 行并 flush。
     *
     * @param payload SSE data 负载（原样透传）
     * @return false = 客户端断连（应用层应取消上游）；未 open 时同样返回 false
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

    /**
     * 过渡桥接：调用点改为 open 后删除（数据面用例改造前的临时兼容）。
     *
     * @param traceId 业务追踪号（ULID）
     */
    default void onReady(String traceId) {
        open(traceId);
    }
}

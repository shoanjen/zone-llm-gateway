package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.service.request.PipelineCall;
import reactor.core.publisher.Flux;

/**
 * 网关管道用例契约：数据面与 Playground 共用的唯一调用入口（design D1）。
 * 治理顺序 = 限流(QPM) → 并发 → 配额预检 → 容灾转发 → 计量（异步）→ 配额累加。
 * 接口与实现分离：接口在本包、实现在 .impl 子包（对齐模板手册 §5.3）。
 */
public interface DataPlanePipelineService {

    /**
     * 治理前置（QPM/并发/配额预检），Playground 与数据面一致；返回 null=通过，异常=治理拒绝。
     */
    void checkGovernance(PipelineContext ctx);

    void releaseConcurrency(PipelineContext ctx);

    /**
     * 非流式执行（治理由调用方先做）：容灾 → 计量 → 配额累加。
     */
    NonStreamResult runNonStream(PipelineCall call);

    /**
     * 流式执行：治理由调用方先做；返回包装了计量的帧流（payload 为 data: 行负载）。
     */
    Flux<UpstreamFrame> runStream(PipelineCall call);

    /**
     * 流式 + 元数据（Playground 用）。
     */
    StreamRun runStreamDetailed(PipelineCall call);

    /**
     * 非流式执行结果。
     */
    record NonStreamResult(com.alibaba.fastjson2.JSONObject body, String channelCode,
                           String channelId, int retried, String traceId) {
    }

    /**
     * 流式 + 元数据（Playground 用）：结束后 meta 回填命中渠道/TTFT/tokens/切换次数；metaFuture 在 doFinally 完成时置值。
     */
    record StreamRun(Flux<UpstreamFrame> frames,
                     java.util.concurrent.atomic.AtomicReference<java.util.Map<String, Object>> meta,
                     java.util.concurrent.CompletableFuture<java.util.Map<String, Object>> metaFuture) {
    }
}

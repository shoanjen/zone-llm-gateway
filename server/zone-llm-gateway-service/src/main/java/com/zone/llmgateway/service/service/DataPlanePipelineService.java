package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.service.request.DataPlaneFailureCmd;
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
     *
     * @param ctx 管道调用上下文
     * @throws com.zone.llmgateway.domain.GatewayException QPM 超限（rate_limited/429）、并发占满（429）或配额超限（quota_exceeded/403）
     */
    void checkGovernance(PipelineContext ctx);

    /**
     * 释放并发槽（无 TTL 计数器，泄漏即永久占用——调用方必须在 finally/收尾路径调用）。
     *
     * @param ctx 管道调用上下文（按应用归还额度）
     */
    void releaseConcurrency(PipelineContext ctx);

    /**
     * 非流式执行（治理由调用方先做）：容灾 → 计量 → 配额累加。
     *
     * @param call 管道调用命令（上下文+请求体+运行期解析态）
     * @return 非流式结果（响应体与归因元数据）
     * @throws com.zone.llmgateway.domain.GatewayException 路由不存在（model_not_found/404）或候选穷尽（all_channels_failed/502 等）
     */
    NonStreamResult runNonStream(PipelineCall call);

    /**
     * 流式执行：治理由调用方先做；返回包装了计量的帧流（payload 为 data: 行负载）。
     *
     * @param call 管道调用命令
     * @return 计量旁路帧流（doFinally 内 finalizeStream：状态归因/用量/meta 回填）
     */
    Flux<UpstreamFrame> runStream(PipelineCall call);

    /**
     * 流式 + 元数据（Playground 用）。
     *
     * @param call 管道调用命令
     * @return 帧流与 meta 回填句柄（metaFuture 在 doFinally 完成时置值）
     */
    StreamRun runStreamDetailed(PipelineCall call);

    /**
     * 记录一条失败访问行：请求在进入计量前失败（认证失败 / 治理拒绝 / 模型不存在 / 容灾穷尽 / 上游拒绝）时，
     * 发布零 token、零成本的用量事件供访问日志与统计归因；不累加配额。
     *
     * @param cmd 失败记录命令（上下文、请求路径与来源、请求模型、失败异常、调用模式、摘要、耗时）
     */
    void recordFailure(DataPlaneFailureCmd cmd);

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

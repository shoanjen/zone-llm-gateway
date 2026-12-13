package com.zone.llmgateway.service.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.common.util.SensitiveMasker;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.service.request.DataPlaneAuthCmd;
import com.zone.llmgateway.service.request.DataPlaneChatCmd;
import com.zone.llmgateway.service.request.DataPlaneFailureCmd;
import com.zone.llmgateway.service.request.PipelineCall;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import com.zone.llmgateway.service.service.DataPlaneAuthService;
import com.zone.llmgateway.service.service.DataPlaneChatAppService;
import com.zone.llmgateway.service.service.DataPlanePipelineService;
import com.zone.llmgateway.service.service.DataPlaneStreamSink;
import com.zone.middleware.common.util.JsonUtil;
import lombok.RequiredArgsConstructor;
import org.reactivestreams.Subscription;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 数据面 chat 用例实现（FR-01/09）：认证后编排（摘要加工/治理/订阅接线/300ms 断连轮询/
 * dispose/错误事件组装/并发释放）的唯一归属地；wire protocol 经 DataPlaneStreamSink
 * 由接入层逐字节写出。
 * 失败语义：进入计量前的失败（认证/治理/容灾穷尽等）补发失败访问行后原样抛出；
 * 流式首帧前失败同样抛出（响应头尚未提交，由异常处理器返回真实状态码的错误体）；
 * 流式首帧后的上游错误→错误事件（无 [DONE]）；客户端断开→取消上游、退出等待并归还并发槽。
 */
@Service
@RequiredArgsConstructor
public class DataPlaneChatAppServiceImpl implements DataPlaneChatAppService {

    private final DataPlaneAuthService dataPlaneAuthService;
    private final DataPlanePipelineService pipeline;
    private final GatewayProperties props;

    /**
     * 非流式对话：认证+摘要+治理+容灾+计量全链，finally 释放并发额度；进入计量前的失败补发访问行。
     */
    @Override
    public NonStreamChatResult chatOnce(DataPlaneChatCmd cmd, JSONObject body) {
        return guard("chatOnce", () -> doChatOnce(cmd, body));
    }

    private NonStreamChatResult doChatOnce(DataPlaneChatCmd cmd, JSONObject body) {
        PipelineContext ctx = authenticateOrRecord(cmd, body, false);
        PipelineCall call = newCallWithSummary(ctx, body);
        checkGovernanceOrRecord(ctx, call, false);
        try {
            DataPlanePipelineService.NonStreamResult result = pipeline.runNonStream(call);
            return new NonStreamChatResult(result.body(), result.channelCode(), result.retried(), ctx.getTraceId());
        } catch (RuntimeException e) {
            recordFailure(ctx, call, e, false);
            throw e;
        } finally {
            pipeline.releaseConcurrency(ctx);
        }
    }

    /**
     * 流式对话：首帧就绪后才打开流；此前的失败以定码异常抛出，sink 不被触碰。
     */
    @Override
    public void chatStreaming(DataPlaneChatCmd cmd, JSONObject body, DataPlaneStreamSink sink) {
        guardRun("chatStreaming", () -> doChatStreaming(cmd, body, sink));
    }

    private void doChatStreaming(DataPlaneChatCmd cmd, JSONObject body, DataPlaneStreamSink sink) {
        PipelineContext ctx = authenticateOrRecord(cmd, body, true);
        PipelineCall call = newCallWithSummary(ctx, body);
        call.setCallMode("stream");
        checkGovernanceOrRecord(ctx, call, true);
        Flux<UpstreamFrame> frames;
        try {
            frames = pipeline.runStream(call); // 返回即首帧就绪
        } catch (RuntimeException e) {
            recordFailure(ctx, call, e, true);
            pipeline.releaseConcurrency(ctx);
            throw e;
        }
        try {
            sink.open(ctx.getTraceId()); // 此刻才提交响应头
        } catch (RuntimeException e) {
            // 响应头未能提交：作废已就绪的上游。订阅被取消时管道已按 client_aborted 记下这次请求的访问行，
            // 应用层不再补第二条（每次请求恰好一条），只留告警
            frames.subscribe().dispose();
            ZoneLog.warn("DataPlaneChatAppServiceImpl", "doChatStreaming",
                    "流式响应头提交失败，已取消上游 traceId={}: {}", ctx.getTraceId(), e.toString());
            pipeline.releaseConcurrency(ctx);
            throw new GatewayException(GatewayErrorCode.INTERNAL_ERROR, "stream response unavailable", e);
        }
        try {
            pump(frames, sink, ctx.getTraceId());
        } finally {
            pipeline.releaseConcurrency(ctx);
        }
    }

    /**
     * 认证；失败时补一条无上下文的失败访问行（trace、路径、来源 IP、请求模型、状态码与错误码）后原样抛出。
     */
    private PipelineContext authenticateOrRecord(DataPlaneChatCmd cmd, JSONObject body, boolean stream) {
        try {
            return authenticate(cmd, body);
        } catch (RuntimeException e) {
            recordQuietly(new DataPlaneFailureCmd(null, cmd.path(), cmd.clientIp(),
                    body.getString("model"), e, stream, null, 0));
            throw e;
        }
    }

    /**
     * 治理前置；被拒时补一条失败访问行后原样抛出（此刻未持有并发槽，不归还）。
     */
    private void checkGovernanceOrRecord(PipelineContext ctx, PipelineCall call, boolean stream) {
        try {
            pipeline.checkGovernance(ctx);
        } catch (RuntimeException e) {
            recordFailure(ctx, call, e, stream);
            throw e;
        }
    }

    /**
     * 补发失败访问行（认证后的失败：带应用、密钥、摘要与耗时）。
     * 模型别名取认证上下文：容灾引擎会就地改写请求体的 model 为上游模型名，不能再从请求体读。
     */
    private void recordFailure(PipelineContext ctx, PipelineCall call, RuntimeException failure, boolean stream) {
        recordQuietly(new DataPlaneFailureCmd(ctx, ctx.getPath(), ctx.getClientIp(), ctx.getAlias(),
                failure, stream, call.getSummary(), ctx.elapsedMs()));
    }

    /**
     * 发布失败访问行；记录本身出错（已由管道层留痕）不得改变请求结果，只留告警。
     */
    private void recordQuietly(DataPlaneFailureCmd cmd) {
        try {
            pipeline.recordFailure(cmd);
        } catch (RuntimeException e) {
            ZoneLog.warn("DataPlaneChatAppServiceImpl", "recordQuietly",
                    "失败访问行记录失败 path={}: {}", cmd.path(), e.toString());
        }
    }

    private PipelineContext authenticate(DataPlaneChatCmd cmd, JSONObject body) {
        return dataPlaneAuthService.authenticate(new DataPlaneAuthCmd(cmd.bearerToken(), cmd.clientIp(), body.getString("model"), cmd.path()));
    }

    /**
     * 请求摘要（脱敏+截断，开关关闭返回 null）：从 controller 下沉的应用层加工。
     */
    private String buildSummary(JSONObject body) {
        if (!props.getDataPlane().isLogSummary()) {
            return null;
        }
        try {
            Object messages = body.get("messages");
            String raw = messages == null ? body.toJSONString()
                    : JsonUtil.toJson(messages);
            return SensitiveMasker.truncate(SensitiveMasker.maskAll(raw), props.getDataPlane().getSummaryMaxBytes());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 组装管道调用：请求摘要为管道运行期解析态，随 PipelineCall 承载。
     */
    private PipelineCall newCallWithSummary(PipelineContext ctx, JSONObject body) {
        PipelineCall call = new PipelineCall(ctx, body);
        call.setSummary(buildSummary(body));
        return call;
    }

    /**
     * 泵帧：订阅已就绪的帧流并写出，轮询断连，直到流结束、上游出错或客户端断开；
     * 流内错误按协议写错误事件，最后关闭流。
     */
    private void pump(Flux<UpstreamFrame> frames, DataPlaneStreamSink sink, String traceId) {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Subscription> upstream = new AtomicReference<>();
        AtomicReference<Throwable> upstreamErr = new AtomicReference<>();
        // 订阅句柄先于任何帧登记：缓冲的首帧可能在 subscribe 内同步送达
        frames.doOnSubscribe(upstream::set).subscribe(
                frame -> {
                    if (!sink.onFrame(frame.getPayload())) {
                        abortStream(upstream, done);
                    }
                },
                e -> {
                    upstreamErr.set(e);
                    done.countDown();
                },
                done::countDown);
        try {
            // 300ms 轮询：流结束 / 写错误（断连）
            while (!done.await(300, TimeUnit.MILLISECONDS)) {
                if (sink.isBroken()) {
                    abortStream(upstream, done);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            abortStream(upstream, done);
        }
        if (upstreamErr.get() != null && !sink.isBroken()) {
            Throwable e = upstreamErr.get();
            sink.onError(sseErrorJson(e instanceof GatewayException ge ? ge
                    : new GatewayException(GatewayErrorCode.INTERNAL_ERROR, String.valueOf(e)), traceId));
        }
        sink.close();
    }

    /**
     * 取消上游并结束等待：订阅被取消后 Reactor 不再回调完成或出错，等待循环须自行退出。
     */
    private static void abortStream(AtomicReference<Subscription> upstream, CountDownLatch done) {
        Subscription s = upstream.get();
        if (s != null) {
            s.cancel();
        }
        done.countDown();
    }

    /**
     * OpenAI 风格错误事件 wire JSON（{"error":{message,type,code,trace_id}}）。
     */
    private String sseErrorJson(GatewayException e, String traceId) {
        JSONObject errorBody = new JSONObject()
                .fluentPut("message", e.getMessage())
                .fluentPut("type", e.getErrorCode().type())
                .fluentPut("code", e.getErrorCode().code())
                .fluentPut("trace_id", traceId);
        return new JSONObject().fluentPut("error", errorBody).toJSONString();
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }

    private void guardRun(String method, Runnable action) {
        guard(method, () -> {
            action.run();
            return null;
        });
    }
}

package com.zone.llmgateway.service.service.impl;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.common.util.SensitiveMasker;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.service.request.DataPlaneAuthCmd;
import com.zone.llmgateway.service.request.DataPlaneChatCmd;
import com.zone.llmgateway.service.request.PipelineCall;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import com.zone.llmgateway.service.service.DataPlaneAuthService;
import com.zone.llmgateway.service.service.DataPlaneChatAppService;
import com.zone.llmgateway.service.service.DataPlanePipelineService;
import com.zone.llmgateway.service.service.DataPlaneStreamSink;
import com.zone.middleware.common.util.JsonUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 数据面 chat 用例实现（FR-01/09）：认证后编排（摘要加工/治理/订阅接线/300ms 断连轮询/
 * dispose/错误事件组装/并发释放）的唯一归属地；wire protocol 经 DataPlaneStreamSink
 * 由接入层逐字节写出。流式错误时序：订阅后上游错误→错误事件（无 [DONE]）；
 * 首帧前失败（治理/容灾穷尽）→错误事件+[DONE]，保持流式协议完整。
 */
@Service
@RequiredArgsConstructor
public class DataPlaneChatAppServiceImpl implements DataPlaneChatAppService {

    private final DataPlaneAuthService dataPlaneAuthService;
    private final DataPlanePipelineService pipeline;
    private final GatewayProperties props;
    /** 非流式对话：认证+摘要+治理+容灾+计量全链，finally 释放并发额度。 */
    @Override
    public NonStreamChatResult chatOnce(DataPlaneChatCmd cmd, JSONObject body) {
        return guard("chatOnce", () -> doChatOnce(cmd, body));
    }

    private NonStreamChatResult doChatOnce(DataPlaneChatCmd cmd, JSONObject body) {
        PipelineContext ctx = authenticate(cmd, body);
        PipelineCall call = newCallWithSummary(ctx, body);
        pipeline.checkGovernance(ctx);
        try {
            DataPlanePipelineService.NonStreamResult result = pipeline.runNonStream(call);
            return new NonStreamChatResult(result.body(), result.channelCode(), result.retried(), ctx.getTraceId());
        } finally {
            pipeline.releaseConcurrency(ctx);
        }
    }
    /** 流式对话：订阅接线与断连轮询在应用层； */
    @Override
    public void chatStreaming(DataPlaneChatCmd cmd, JSONObject body, DataPlaneStreamSink sink) {
        guardRun("chatStreaming", () -> doChatStreaming(cmd, body, sink));
    }

    private void doChatStreaming(DataPlaneChatCmd cmd, JSONObject body, DataPlaneStreamSink sink) {
        PipelineContext ctx = authenticate(cmd, body);
        sink.onReady(ctx.getTraceId());
        PipelineCall call = newCallWithSummary(ctx, body);
        call.setCallMode("stream");
        pipeline.checkGovernance(ctx);
        try {
            Flux<UpstreamFrame> frames = pipeline.runStream(call);
            CountDownLatch done = new CountDownLatch(1);
            AtomicReference<Disposable> sub = new AtomicReference<>();
            AtomicReference<Throwable> upstreamErr = new AtomicReference<>();
            sub.set(frames.subscribe(
                    frame -> {
                        if (!sink.onFrame(frame.getPayload())) {
                            // 客户端断连 → 取消上游（pipeline doFinally 记录 clientAborted + 计量）
                            sub.get().dispose();
                        }
                    },
                    e -> {
                        upstreamErr.set(e);
                        done.countDown();
                    },
                    () -> done.countDown()));
            try {
                // 300ms 轮询：流结束 / 写错误（断连）
                while (!done.await(300, TimeUnit.MILLISECONDS)) {
                    if (sink.isBroken()) {
                        sub.get().dispose();
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                sub.get().dispose();
            }
            if (upstreamErr.get() != null) {
                Throwable e = upstreamErr.get();
                sink.onError(sseErrorJson(e instanceof GatewayException ge ? ge
                        : new GatewayException(GatewayErrorCode.INTERNAL_ERROR, String.valueOf(e)), ctx.getTraceId()));
            }
            sink.close();
        } catch (GatewayException e) {
            // 首帧前失败（治理/容灾穷尽）：OpenAI 风格错误事件 + [DONE]，保持流式协议完整
            sink.onError(sseErrorJson(e, ctx.getTraceId()));
            sink.onFrame("[DONE]");
            sink.close();
            pipeline.releaseConcurrency(ctx);
            return;
        } catch (Exception e) {
            sink.onError(sseErrorJson(new GatewayException(GatewayErrorCode.INTERNAL_ERROR, e.toString()), ctx.getTraceId()));
            sink.close();
            pipeline.releaseConcurrency(ctx);
            return;
        }
        pipeline.releaseConcurrency(ctx);
    }

    private PipelineContext authenticate(DataPlaneChatCmd cmd, JSONObject body) {
        return dataPlaneAuthService.authenticate(new DataPlaneAuthCmd(cmd.bearerToken(), cmd.clientIp(), body.getString("model"), cmd.path()));
    }

    /** 请求摘要（脱敏+截断，开关关闭返回 null）：从 controller 下沉的应用层加工。 */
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

    /** OpenAI 风格错误事件 wire JSON（{"error":{message,type,code,trace_id}}）。 */
        /** 组装管道调用：请求摘要为管道运行期解析态，随 PipelineCall 承载。 */
    private PipelineCall newCallWithSummary(PipelineContext ctx, JSONObject body) {
        PipelineCall call = new PipelineCall(ctx, body);
        call.setSummary(buildSummary(body));
        return call;
    }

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

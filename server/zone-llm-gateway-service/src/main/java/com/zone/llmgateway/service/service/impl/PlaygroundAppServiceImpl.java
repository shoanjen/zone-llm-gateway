package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.trace.TraceIds;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.service.request.PipelineCall;
import com.zone.llmgateway.service.request.PlaygroundChatReq;
import com.zone.llmgateway.service.response.PlayChatRes;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import com.zone.llmgateway.service.service.DataPlanePipelineService;
import com.zone.llmgateway.service.service.PlaygroundAppService;
import com.zone.llmgateway.service.service.PlaygroundStreamSink;
import com.zone.middleware.common.util.JsonUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.Disposable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Playground 调试台用例（FR-21 / spec admin-api R8）：进程内直调数据面管线（design D1），
 * 治理/路由/容灾/计量语义与数据面完全一致；调用归属 "playground" 虚拟应用。
 * 流式订阅接线、meta 回填（3s 超时兜底）、并发额度释放（complete/error/断连一次性）都在本用例内；
 * web 层仅以 PlaygroundStreamSink 适配 SseEmitter。
 */
@Service
@RequiredArgsConstructor
public class PlaygroundAppServiceImpl implements PlaygroundAppService {

    /** 批 3a 契约项：meta 附项目预算三态（未设预算不带键，管理面展示用；数据面零变化）。 */
    private void enrichBudget(Map<String, Object> meta, com.zone.llmgateway.domain.valueobject.PipelineContext ctx) {
        try {
            var app = ctx.getApp();
            if (app == null || app.getBudgetLimit() == null) {
                return;
            }
            var used = usageSnapshot.monthCost(com.zone.llmgateway.domain.gateway.UsageSnapshotQuery.TARGET_APP, app.getId());
            meta.put("budgetStatus", app.budgetStateOf(used).name());
        } catch (Exception ignore) {
            // meta 观测增强失败不影响对话结果
        }
    }

    /**
     * 流式 meta 回填等待窗口（慢模型兜底，超时降级 error 提示）。
     */
    private static final long META_WAIT_SECONDS = 3;

    private final DataPlanePipelineService pipeline;
    private final GatewayConfigRepository configRepository;
    private final com.zone.llmgateway.domain.gateway.UsageSnapshotQuery usageSnapshot;

    /**
     * Playground 非流式对话（治理+容灾+计量全链路；失败释放并发额度）。
     */
    @Override
    public PlayChatRes chatOnce(PlaygroundChatReq req) {
        return guard("chatOnce", () -> doChatOnce(req));
    }

    private PlayChatRes doChatOnce(PlaygroundChatReq req) {
        PipelineContext ctx = playgroundContext(req.getModel());
        PipelineCall call = new PipelineCall(ctx, req.toBody());
        pipeline.checkGovernance(call.ctx());
        try {
            DataPlanePipelineService.NonStreamResult result = pipeline.runNonStream(call);
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("channel", result.channelCode());
            meta.put("retried", result.retried());
            meta.put("ttftMs", null);
            meta.put("tokens", null);
            meta.put("traceId", ctx.getTraceId());
            enrichBudget(meta, ctx);
            return new PlayChatRes(result.body(), meta);
        } finally {
            // 全路径释放（并发限制器无 TTL，泄漏即永久占用——usage-governance spec）
            pipeline.releaseConcurrency(ctx);
        }
    }

    /**
     * Playground 流式对话：订阅接线与事件时序在应用层完成；sink 回调交付，客户端断连由 dispose 兜底。
     */
    @Override
    public void chatStreaming(PlaygroundChatReq req, PlaygroundStreamSink sink) {
        guardRun("chatStreaming", () -> doChatStreaming(req, sink));
    }

    private void doChatStreaming(PlaygroundChatReq req, PlaygroundStreamSink sink) {
        PipelineContext ctx = playgroundContext(req.getModel());
        PipelineCall call = new PipelineCall(ctx, req.toBody());
        call.setCallMode("stream");
        pipeline.checkGovernance(call.ctx());
        // 完成/异常/超时均释放并发额度（一次性）
        AtomicBoolean released = new AtomicBoolean(false);
        Runnable release = () -> {
            if (released.compareAndSet(false, true)) {
                pipeline.releaseConcurrency(ctx);
            }
        };
        try {
            DataPlanePipelineService.StreamRun run = pipeline.runStreamDetailed(call);
            AtomicReference<Disposable> downstream = new AtomicReference<>();
            // 订阅终止（完成/出错/取消）即归还并发额度：客户端断开只会触发取消，而取消不回调完成或出错，
            // 原两条回调内的释放走不到；与它们由 released 标志去重。
            // 订阅句柄先于任何帧登记（缓冲的首帧会在 subscribe 内同步送达），且必须取 doFinally 之外这一层的句柄：
            // 取消它才会经过 doFinally，直接取消更内层的订阅会绕过释放
            downstream.set(run.frames()
                    .doFinally(signal -> release.run())
                    .doOnSubscribe(s -> downstream.set(s::cancel))
                    .subscribe(
                    frame -> {
                        if (!frame.isDone()) {
                            try {
                                sink.onFrame(frame.getPayload());
                            } catch (Exception e) {
                                Disposable d = downstream.get();
                                if (d != null) {
                                    d.dispose();
                                }
                            }
                        }
                    },
                    err -> {
                        try {
                            sink.onEvent(new PlaygroundStreamSink.SinkEvent("error", errorJson(new StreamFailure(err, ctx.getTraceId()))));
                        } catch (Exception ignore) {
                            // 客户端不可达
                        }
                        sink.onComplete();
                        release.run();
                    },
                    () -> {
                        // meta 异步回填（虚拟线程），meta → [DONE] → complete 固定时序
                        Thread.ofVirtual().name("playground-meta").start(() -> {
                            try {
                                Map<String, Object> meta;
                                try {
                                    meta = run.metaFuture().get(META_WAIT_SECONDS, TimeUnit.SECONDS);
                                } catch (Exception te) {
                                    meta = Map.of("error", "meta unavailable");
                                }
                                Map<String, Object> mutable = new LinkedHashMap<>(meta);
                                enrichBudget(mutable, ctx);
                                sink.onEvent(new PlaygroundStreamSink.SinkEvent("meta", JsonUtil.toJson(mutable)));
                                sink.onFrame("[DONE]");
                                sink.onComplete();
                            } catch (Exception ignore) {
                                // 客户端已断开
                            } finally {
                                release.run();
                            }
                        });
                    }));
        } catch (Exception e) {
            release.run();
            try {
                sink.onEvent(new PlaygroundStreamSink.SinkEvent("error", errorJson(new StreamFailure(e, ctx.getTraceId()))));
            } catch (Exception ignore) {
                // 客户端不可达
            }
            sink.onComplete();
        }
    }

    /**
     * 构造 Playground 调用上下文（app_code=playground 虚拟应用，seed 数据保证存在）。
     */
    private PipelineContext playgroundContext(String alias) {
        App app = configRepository.snapshot().apps().values().stream()
                .filter(a -> "playground".equals(a.getAppCode()))
                .findFirst().orElse(null);
        if (app == null) {
            throw new GatewayException(GatewayErrorCode.INTERNAL_ERROR,
                    "Playground 虚拟应用缺失（seed.sql 应包含 app_code=playground）");
        }
        return PipelineContext.builder()
                .traceId(TraceIds.next())
                .app(app)
                .apiKeyId(null)
                .clientIp("127.0.0.1")
                .alias(alias)
                .path("/v1/chat/completions")
                .startTimeMs(System.currentTimeMillis())
                .build();
    }

    /**
     * 流式错误事件体（OpenAI 风格字段，trace_id 供日志互查）。
     */
    private String errorJson(StreamFailure f) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", String.valueOf(f.err()));
        body.put("type", "gateway_error");
        body.put("code", "stream_error");
        body.put("trace_id", f.traceId());
        return JsonUtil.toJson(body);
    }

    /**
     * 运行失败上下文（入参对象化：异常 + 链路标识）。
     */
    private record StreamFailure(Object err, String traceId) {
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

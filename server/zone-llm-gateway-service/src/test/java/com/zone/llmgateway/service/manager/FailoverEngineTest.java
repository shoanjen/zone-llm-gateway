package com.zone.llmgateway.service.manager;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.*;
import com.zone.llmgateway.domain.gateway.LlmUpstream;
import com.zone.llmgateway.domain.gateway.UpstreamException;
import com.zone.llmgateway.domain.gateway.UpstreamRegistry;
import com.zone.llmgateway.domain.repository.BlacklistRepository;
import com.zone.llmgateway.domain.repository.ChannelHealthRepository;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import com.zone.llmgateway.domain.valueobject.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 容灾引擎单测（spec llm-routing R2/R3）：429 切换 / 穷尽 429→ALL_RATE_LIMITED / 400 不切换 / 402 计数与告警。
 * 断言语义与旧 core FailoverEngineTest 一致（类型换为 domain 接口 mock）。
 */
class FailoverEngineTest {

    private final BlacklistRepository blacklist = Mockito.mock(BlacklistRepository.class);
    private final ChannelHealthRepository health = Mockito.mock(ChannelHealthRepository.class);
    private final GatewayConfigRepository configRepository = Mockito.mock(GatewayConfigRepository.class);
    private final UpstreamRegistry upstreamRegistry = Mockito.mock(UpstreamRegistry.class);
    private final GatewayProperties props = new GatewayProperties();

    /**
     * provider → 响应策略
     */
    private final Map<String, Function<UpstreamCall, UpstreamResult>> handlers = new HashMap<>();
    private final AtomicInteger modelASeen = new AtomicInteger();
    private final AtomicInteger modelBSeen = new AtomicInteger();

    private static Provider provider(String code) {
        Provider p = new Provider();
        p.setCode(code);
        p.setDisplayName(code);
        p.setAdapter(code);
        p.setStatus(1);
        return p;
    }

    @BeforeEach
    void setupSnapshot() {
        Channel ch1 = new Channel();
        ch1.setId(1L);
        ch1.setCode("ch-1");
        ch1.setProvider("fakeA");
        ch1.setTimeoutMs(5000);
        Channel ch2 = new Channel();
        ch2.setId(2L);
        ch2.setCode("ch-2");
        ch2.setProvider("fakeB");
        ch2.setTimeoutMs(5000);

        Model m1 = new Model();
        m1.setId(11L);
        m1.setModelName("model-a");
        m1.setPriceIn(new java.math.BigDecimal("2"));
        m1.setPriceOut(new java.math.BigDecimal("8"));
        Model m2 = new Model();
        m2.setId(12L);
        m2.setModelName("model-b");

        Route route = new Route();
        route.setId(100L);
        route.setAlias("test");
        route.setMaxFailover(3);
        route.setStatus(1);

        RouteTarget t1 = new RouteTarget();
        t1.setRouteId(100L);
        t1.setChannelId(1L);
        t1.setModelId(11L);
        t1.setPriority(100);
        t1.setWeight(100);
        t1.setDegraded(0);
        t1.setEnabled(1);
        RouteTarget t2 = new RouteTarget();
        t2.setRouteId(100L);
        t2.setChannelId(2L);
        t2.setModelId(12L);
        t2.setPriority(200);
        t2.setWeight(100);
        t2.setDegraded(0);
        t2.setEnabled(1);

        ChannelView ci1 = new ChannelView(ch1, "key-a", ChannelView.STATUS_ENABLED, null);
        ChannelView ci2 = new ChannelView(ch2, "key-b", ChannelView.STATUS_ENABLED, null);
        List<TargetRef> targets = List.of(new TargetRef(t1, m1, ci1), new TargetRef(t2, m2, ci2));
        RouteView info = new RouteView(route, targets);
        Map<String, Provider> providers = new HashMap<>();
        providers.put("fakeA", provider("fakeA"));
        providers.put("fakeB", provider("fakeB"));
        ConfigSnapshot snapshot = new ConfigSnapshot(
                Map.of(1L, ci1, 2L, ci2), Map.of(11L, m1, 12L, m2),
                Map.of("test", info), Map.of(100L, info), Map.of(), providers, List.of(info));
        Mockito.when(configRepository.snapshot()).thenReturn(snapshot);
        Mockito.when(upstreamRegistry.get("fakeA")).thenAnswer(inv ->
                Optional.of(fakeAdapter("fakeA", modelASeen)));
        Mockito.when(upstreamRegistry.get("fakeB")).thenAnswer(inv ->
                Optional.of(fakeAdapter("fakeB", modelBSeen)));
    }

    private LlmUpstream fakeAdapter(String name, AtomicInteger seen) {
        return new LlmUpstream() {
            @Override
            public String provider() {
                return name;
            }

            @Override
            public UpstreamResult complete(UpstreamCall call) {
                seen.incrementAndGet();
                return handlers.getOrDefault(name, h -> UpstreamResult.builder().httpStatus(200).body(new JSONObject()).build()).apply(call);
            }

            @Override
            public Flux<UpstreamFrame> stream(UpstreamCall call) {
                return Flux.empty();
            }
        };
    }

    /** 流式阶段直接失败的上游（首帧前以指定状态码报错）。 */
    private LlmUpstream failingStreamAdapter(String name, int status) {
        return new LlmUpstream() {
            @Override
            public String provider() {
                return name;
            }

            @Override
            public UpstreamResult complete(UpstreamCall call) {
                throw UpstreamException.http(status, "down");
            }

            @Override
            public Flux<UpstreamFrame> stream(UpstreamCall call) {
                return Flux.error(UpstreamException.http(status, "down"));
            }
        };
    }

    private FailoverEngine engine() {
        return new FailoverEngine(configRepository, blacklist, health, upstreamRegistry, props);
    }

    private JSONObject body() {
        return new JSONObject().fluentPut("messages", new JSONArray().fluentAdd(
                new JSONObject().fluentPut("role", "user").fluentPut("content", "hi")));
    }

    @Test
    void runNonStream_shouldFailoverOn429AndSucceed() {
        handlers.put("fakeA", call -> {
            throw UpstreamException.http(429, "{\"error\":\"rate limited\"}");
        });
        handlers.put("fakeB", call -> UpstreamResult.builder().httpStatus(200)
                .body(new JSONObject().fluentPut("id", "ok"))
                .usage(new JSONObject().fluentPut("prompt_tokens", 3).fluentPut("completion_tokens", 2).fluentPut("total_tokens", 5))
                .build());

        FailoverEngine.NonStreamOutcome outcome = engine().runNonStream(body(), "test");
        assertEquals(1, outcome.retried());
        assertEquals(2, outcome.getAttempts().size());
        assertEquals("ch-2", outcome.getAttempts().get(1).channelCode());
        verify(blacklist).blacklist(eq(1L), anyInt(), eq("rate_limited"));
        assertEquals(1, modelBSeen.get());
    }

    @Test
    void runNonStream_exhausted429_shouldThrowAllRateLimited() {
        handlers.put("fakeA", call -> {
            throw UpstreamException.http(429, "limited");
        });
        handlers.put("fakeB", call -> {
            throw UpstreamException.http(429, "limited");
        });
        GatewayException e = assertThrows(GatewayException.class,
                () -> engine().runNonStream(body(), "test"));
        assertEquals(GatewayErrorCode.ALL_RATE_LIMITED, e.getErrorCode());
        assertTrue(e.getMessage().contains("2 candidates"), e.getMessage());
    }

    @Test
    void runNonStream_http400_shouldNotFailover() {
        handlers.put("fakeA", call -> {
            throw UpstreamException.http(400, "{\"error\":{\"message\":\"bad messages\"}}");
        });
        GatewayException e = assertThrows(GatewayException.class,
                () -> engine().runNonStream(body(), "test"));
        assertEquals(GatewayErrorCode.BAD_REQUEST, e.getErrorCode());
        assertEquals(1, modelASeen.get(), "400 只尝试一跳");
        assertEquals(0, modelBSeen.get());
        verify(blacklist, never()).blacklist(anyLong(), anyInt(), any());
    }

    @Test
    void runNonStream_http402_shouldCountBalanceFailAndAlert() {
        Mockito.when(blacklist.recordBalanceFail(1L)).thenReturn(true);
        handlers.put("fakeA", call -> {
            throw UpstreamException.http(402, "insufficient balance");
        });
        handlers.put("fakeB", call -> UpstreamResult.builder().httpStatus(200)
                .body(new JSONObject().fluentPut("id", "ok2")).build());
        FailoverEngine.NonStreamOutcome outcome = engine().runNonStream(body(), "test");
        verify(blacklist).recordBalanceFail(1L);
        // 站内通知已退役（migrate-logging-to-platform）：402 长拉黑仅留诊断日志，业务链路不受影响
        assertEquals("ch-2", outcome.getAttempts().get(1).channelCode());
    }

    @Test
    void runNonStream_blacklistedChannelSkipped() {
        Mockito.when(blacklist.isBlacklisted(1L)).thenReturn(true);
        handlers.put("fakeB", call -> UpstreamResult.builder().httpStatus(200)
                .body(new JSONObject().fluentPut("id", "direct-b")).build());
        FailoverEngine.NonStreamOutcome outcome = engine().runNonStream(body(), "test");
        assertEquals(0, outcome.retried());
        assertEquals("ch-2", outcome.getAttempts().get(0).channelCode());
        assertEquals(0, modelASeen.get(), "拉黑渠道不产生上游调用");
    }

    // ===== 失败异常携带每跳尝试（失败访问行的归因来源） =====

    @Test
    void runNonStream_exhausted_shouldCarryEachHopInOrder() {
        handlers.put("fakeA", call -> {
            throw UpstreamException.http(503, "down");
        });
        handlers.put("fakeB", call -> {
            throw UpstreamException.http(500, "boom");
        });
        GatewayException e = assertThrows(GatewayException.class,
                () -> engine().runNonStream(body(), "test"));
        assertEquals(List.of("ch-1", "ch-2"),
                e.getAttempts().stream().map(UpstreamAttempt::channelCode).toList());
        assertEquals(List.of("http_503", "http_500"),
                e.getAttempts().stream().map(UpstreamAttempt::outcome).toList());
    }

    @Test
    void runNonStream_http400_shouldCarryOnlyRejectedHop() {
        handlers.put("fakeA", call -> {
            throw UpstreamException.http(400, "{\"error\":{\"message\":\"bad\"}}");
        });
        GatewayException e = assertThrows(GatewayException.class,
                () -> engine().runNonStream(body(), "test"));
        assertEquals(1, e.getAttempts().size());
        assertEquals("http_400", e.getAttempts().get(0).outcome());
    }

    @Test
    void runStream_exhausted_shouldCarryEachHopInOrder() {
        Mockito.when(upstreamRegistry.get("fakeA")).thenReturn(Optional.of(failingStreamAdapter("fakeA", 503)));
        Mockito.when(upstreamRegistry.get("fakeB")).thenReturn(Optional.of(failingStreamAdapter("fakeB", 500)));
        GatewayException e = assertThrows(GatewayException.class,
                () -> engine().runStream(body(), "test", 1000));
        assertEquals(List.of("ch-1", "ch-2"),
                e.getAttempts().stream().map(UpstreamAttempt::channelCode).toList());
    }

    // ===== 首帧之后上游出错：帧流必须以错误终止（否则客户端连接与并发槽永久挂起） =====

    @Test
    void runStream_upstreamErrorAfterFirstFrame_shouldTerminateFramesWithError() {
        Mockito.when(upstreamRegistry.get("fakeA")).thenReturn(Optional.of(new LlmUpstream() {
            @Override
            public String provider() {
                return "fakeA";
            }

            @Override
            public UpstreamResult complete(UpstreamCall call) {
                throw UpstreamException.http(500, "down");
            }

            @Override
            public Flux<UpstreamFrame> stream(UpstreamCall call) {
                return Flux.just(new UpstreamFrame("a", false, null, null))
                        .concatWith(Flux.<UpstreamFrame>error(UpstreamException.timeout("stream idle timeout"))
                                .delaySubscription(java.time.Duration.ofMillis(100)));
            }
        }));
        FailoverEngine.StreamSession session = engine().runStream(body(), "test", 1000);
        assertTimeoutPreemptively(Duration.ofSeconds(3), () ->
                assertThrows(Throwable.class, () -> session.getFrames().blockLast()),
                "首帧后上游出错，帧流应以错误信号终止");
    }
}

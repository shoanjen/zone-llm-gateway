package com.zone.llmgateway.infrastructure.gateway;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.zone.llmgateway.domain.gateway.UpstreamException;
import com.zone.llmgateway.domain.valueobject.UpstreamCall;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.domain.valueobject.UpstreamResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import reactor.test.StepVerifier;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 本地桩 HTTP 服务联调（3.4）：URL 拼接、鉴权头透传、非流式解析、SSE 逐帧、错误分类与超时。
 */
class OpenAiCompatUpstreamHttpTest {

    private static HttpServer server;
    private static int port;
    private static volatile String lastAuthHeader;
    private static volatile String lastBody;

    private final OpenAiCompatUpstream adapter = new OpenAiCompatUpstream() {
        @Override
        public String provider() {
            return "openai_compat";
        }
    };

    @BeforeAll
    static void startStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", OpenAiCompatUpstreamHttpTest::handle);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        port = server.getAddress().getPort();
    }

    @AfterAll
    static void stopStub() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static void handle(HttpExchange ex) throws IOException {
        lastAuthHeader = ex.getRequestHeaders().getFirst("Authorization");
        lastBody = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        JSONObject req = JSON.parseObject(lastBody);
        String mode = req.getString("x-test-mode");

        int status = 200;
        byte[] bytes;
        switch (mode == null ? "ok" : mode) {
            case "http429", "http400" -> {
                status = "http429".equals(mode) ? 429 : 400;
                bytes = ("{\"error\":{\"message\":\"stub " + status + "\"}}").getBytes(StandardCharsets.UTF_8);
            }
            case "slow" -> {
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                bytes = okJson();
            }
            case "sse" -> {
                String chunk1 = "data: {\"id\":\"1\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"你\"}}]}\n\n";
                String chunk2 = "data: {\"id\":\"1\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"好\"}}]}\n\n";
                String usage = "data: {\"id\":\"1\",\"choices\":[],\"usage\":{\"prompt_tokens\":5,\"completion_tokens\":2,\"total_tokens\":7}}\n\n";
                String done = "data: [DONE]\n\n";
                ex.getResponseHeaders().add("Content-Type", "text/event-stream;charset=utf-8");
                bytes = (chunk1 + chunk2 + usage + done).getBytes(StandardCharsets.UTF_8);
            }
            default -> bytes = okJson();
        }
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static byte[] okJson() {
        return "{\"id\":\"cmpl-1\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"pong\"},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":3,\"completion_tokens\":1,\"total_tokens\":4}}"
                .getBytes(StandardCharsets.UTF_8);
    }

    private UpstreamCall call(String mode, int timeoutMs) {
        JSONObject body = new JSONObject()
                .fluentPut("model", "test-model")
                .fluentPut("messages", new JSONArray().fluentAdd(new JSONObject().fluentPut("role", "user").fluentPut("content", "ping")))
                .fluentPut("x-test-mode", mode);
        return UpstreamCall.builder()
                .provider("openai_compat")
                .channelId(99L)
                .channelCode("stub")
                .model("test-model")
                .baseUrl("http://127.0.0.1:" + port + "/v1/")
                .apiKey("stub-key-123")
                .body(body)
                .connectTimeoutMs(1000)
                .responseTimeoutMs(timeoutMs)
                .streamIdleTimeoutMs(5000)
                .build();
    }

    @Test
    void chatUrl_shouldNormalizeBase() {
        assertEquals("http://a/api/v4/chat/completions", OpenAiCompatUpstream.chatUrl("http://a/api/v4"));
        assertEquals("http://a/api/v4/chat/completions", OpenAiCompatUpstream.chatUrl("http://a/api/v4/"));
        assertEquals("http://a/api/v4/chat/completions", OpenAiCompatUpstream.chatUrl("http://a/api/v4/chat/completions"));
    }

    @Test
    void complete_shouldParseBodyAndForwardAuth() {
        UpstreamResult r = adapter.complete(call("ok", 10_000));
        assertEquals(200, r.getHttpStatus());
        assertEquals("pong", r.getBody().getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content"));
        assertEquals(4, r.getUsage().getIntValue("total_tokens"));
        assertEquals("Bearer stub-key-123", lastAuthHeader);
        assertTrue(lastBody.contains("test-model"), "请求体应原样透传");
    }

    @Test
    void stream_shouldEmitFramesFaithfully() {
        List<UpstreamFrame> frames = adapter.stream(call("sse", 10_000)).collectList().block();
        assertNotNull(frames);
        assertEquals(4, frames.size(), "2 增量 + 1 usage + 1 DONE");
        assertTrue(frames.get(0).getPayload().contains("你"));
        assertEquals(7, frames.get(2).getUsage().getIntValue("total_tokens"));
        assertTrue(frames.get(3).isDone());
    }

    @Test
    void complete_http429_shouldBeRetryable() {
        try {
            adapter.complete(call("http429", 10_000));
            fail("应抛出 UpstreamException");
        } catch (UpstreamException e) {
            assertEquals(429, e.getHttpStatus());
            assertTrue(e.retryable());
        }
    }

    @Test
    void complete_http400_shouldNotBeRetryable() {
        try {
            adapter.complete(call("http400", 10_000));
            fail("应抛出 UpstreamException");
        } catch (UpstreamException e) {
            assertEquals(400, e.getHttpStatus());
            assertTrue(!e.retryable(), "客户端语义错误不可重试");
        }
    }

    @Test
    void complete_slow_shouldTimeout() {
        StepVerifier.create(reactor.core.publisher.Mono.fromCallable(() -> adapter.complete(call("slow", 300))))
                .expectErrorSatisfies(e -> {
                    assertTrue(e instanceof UpstreamException);
                    assertTrue(((UpstreamException) e).isTimeout(), "应识别为超时: " + e.getMessage());
                })
                .verify();
    }
}

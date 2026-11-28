package com.zone.llmgateway.infrastructure.gateway;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.domain.gateway.UpstreamException;
import com.zone.llmgateway.domain.valueobject.UpstreamCall;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.domain.valueobject.UpstreamResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MockUpstreamTest {

    private final MockUpstream upstream = new MockUpstream();

    private UpstreamCall call(JSONObject mockConfig) {
        return UpstreamCall.builder()
                .provider("mock")
                .channelId(4L)
                .channelCode("mock-01")
                .model("mock-chat")
                .body(new JSONObject().fluentPut("messages", new JSONArray().fluentAdd(
                        new JSONObject().fluentPut("role", "user").fluentPut("content", "hello mock"))))
                .mockConfig(mockConfig)
                .build();
    }

    @Test
    void stream_shouldEmitChunksThenDoneWithUsage() {
        JSONObject cfg = new JSONObject().fluentPut("chunkIntervalMs", 1).fluentPut("totalTokens", 40);
        List<UpstreamFrame> frames = upstream.stream(call(cfg)).collectList().block();
        assertNotNull(frames);
        UpstreamFrame done = frames.get(frames.size() - 1);
        assertTrue(done.isDone());
        assertTrue(frames.size() > 5, "应切出多帧，实际 " + frames.size());
        UpstreamFrame last = frames.get(frames.size() - 2);
        assertEquals("stop", last.getFinishReason());
        assertNotNull(last.getUsage());
        assertEquals(40, last.getUsage().getIntValue("completion_tokens"));
    }

    @Test
    void stream_failRateOne_shouldInjectFailCode() {
        JSONObject cfg = new JSONObject().fluentPut("failRate", 1.0).fluentPut("failCode", 429);
        try {
            upstream.stream(call(cfg)).collectList().block();
            fail("应注入 429");
        } catch (UpstreamException e) {
            assertEquals(429, e.getHttpStatus());
            assertTrue(e.retryable());
        }
    }

    @Test
    void complete_failRateOne_shouldThrowInjectedCode() {
        JSONObject cfg = new JSONObject().fluentPut("failRate", 1.0).fluentPut("failCode", 402);
        try {
            upstream.complete(call(cfg));
            fail("应注入 402");
        } catch (UpstreamException e) {
            assertEquals(402, e.getHttpStatus());
            assertTrue(UpstreamException.isRetryable(e.getHttpStatus()));
        }
    }

    @Test
    void complete_shouldReturnUsage() {
        UpstreamResult result = upstream.complete(call(new JSONObject()));
        assertEquals(200, result.getHttpStatus());
        assertNotNull(result.getUsage());
        assertTrue(result.getUsage().getIntValue("total_tokens") > 0);
    }
}

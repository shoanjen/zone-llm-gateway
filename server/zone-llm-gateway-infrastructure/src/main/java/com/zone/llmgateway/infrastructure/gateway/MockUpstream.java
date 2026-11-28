package com.zone.llmgateway.infrastructure.gateway;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.domain.gateway.LlmUpstream;
import com.zone.llmgateway.domain.gateway.UpstreamException;
import com.zone.llmgateway.domain.valueobject.UpstreamCall;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.domain.valueobject.UpstreamResult;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Mock 渠道适配（FR-17）：进程内模拟流式输出与故障注入，不发起真实网络调用、不消耗真实额度。
 * 配置取自 gw_channel.extra：chunkIntervalMs / totalTokens / failRate / failCode(402/429/500/504)。
 */
@Component
public class MockUpstream implements LlmUpstream {

    private static final String MOCK_TEXT = "这是一段由 Mock 渠道模拟生成的流式回复，用于容灾演示、联调与压测，"
            + "它不会消耗任何真实模型额度。网关会将其按配置的节奏逐帧转发给下游调用方。";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Override
    public String provider() {
        return "mock";
    }

    @Override
    public UpstreamResult complete(UpstreamCall call) {
        maybeFail(call);
        JSONObject cfg = mockConfig(call);
        int total = cfg.getIntValue("totalTokens", 60);
        int promptTokens = estimatePromptTokens(call);
        JSONObject body = baseChunk(call)
                .fluentPut("choices", new JSONArray()
                        .fluentAdd(new JSONObject()
                                .fluentPut("index", 0)
                                .fluentPut("message", new JSONObject()
                                        .fluentPut("role", "assistant")
                                        .fluentPut("content", MOCK_TEXT))
                                .fluentPut("finish_reason", "stop")))
                .fluentPut("usage", usage(promptTokens, total))
                .fluentPut("object", "chat.completion");
        return UpstreamResult.builder().httpStatus(200).body(body).usage(body.getJSONObject("usage")).costMs(5).build();
    }

    @Override
    public Flux<UpstreamFrame> stream(UpstreamCall call) {
        maybeFail(call);
        JSONObject cfg = mockConfig(call);
        int interval = Math.max(cfg.getIntValue("chunkIntervalMs", 80), 10);
        int total = Math.max(cfg.getIntValue("totalTokens", 60), 8);
        int promptTokens = estimatePromptTokens(call);

        // 按 2 字符切分为小块，模拟增量输出
        List<String> pieces = split(MOCK_TEXT, 2);

        List<Flux<UpstreamFrame>> frames = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            boolean last = i == pieces.size() - 1;
            JSONObject chunk = baseChunk(call);
            JSONObject choice = new JSONObject().fluentPut("index", 0)
                    .fluentPut("delta", new JSONObject().fluentPut("content", pieces.get(i)));
            if (last) {
                choice.put("finish_reason", "stop");
            }
            chunk.put("choices", new JSONArray().fluentAdd(choice));
            if (last) {
                chunk.put("usage", usage(promptTokens, total));
            }
            frames.add(Flux.just(new UpstreamFrame(chunk.toJSONString(), false,
                    last ? chunk.getJSONObject("usage") : null, last ? "stop" : null)));
        }
        frames.add(Flux.just(new UpstreamFrame(UpstreamFrame.DONE_PAYLOAD, true, null, null)));
        return Flux.concat(frames)
                .delayElements(Duration.ofMillis(interval));
    }

    private void maybeFail(UpstreamCall call) {
        JSONObject cfg = mockConfig(call);
        double failRate = cfg.containsKey("failRate") ? cfg.getDoubleValue("failRate") : 0.0;
        if (failRate <= 0) {
            return;
        }
        if (failRate >= 1.0 || ThreadLocalRandom.current().nextDouble() < failRate) {
            int code = cfg.getIntValue("failCode", 500);
            if (code == 504) {
                throw UpstreamException.timeout("mock injected timeout");
            }
            if (code == 0) {
                throw UpstreamException.network("mock injected network error", null);
            }
            throw UpstreamException.http(code, "{\"error\":{\"message\":\"mock injected failure\"}}");
        }
    }

    private JSONObject mockConfig(UpstreamCall call) {
        return call.getMockConfig() != null ? call.getMockConfig() : new JSONObject();
    }

    private JSONObject baseChunk(UpstreamCall call) {
        return new JSONObject()
                .fluentPut("id", "mockcmpl-" + Long.toHexString(System.nanoTime()))
                .fluentPut("object", "chat.completion.chunk")
                .fluentPut("model", call.getModel())
                .fluentPut("created", System.currentTimeMillis() / 1000);
    }

    private JSONObject usage(int prompt, int completion) {
        return new JSONObject()
                .fluentPut("prompt_tokens", prompt)
                .fluentPut("completion_tokens", completion)
                .fluentPut("total_tokens", prompt + completion);
    }

    private int estimatePromptTokens(UpstreamCall call) {
        String s = call.getBody() == null ? "" : call.getBody().toJSONString();
        return Math.max(1, s.length() / 4);
    }

    private List<String> split(String text, int size) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < text.length(); i += size) {
            out.add(text.substring(i, Math.min(text.length(), i + size)));
        }
        return out;
    }
}

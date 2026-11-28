package com.zone.llmgateway.infrastructure.gateway;

import com.zone.llmgateway.domain.service.UpstreamFrames;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 上游 SSE 录制样本回放：zhipu / deepseek / siliconflow 的真实帧格式抽样。
 */
class UpstreamFramesTest {

    @Test
    void parse_zhipuDeltaChunk() {
        String line = "data: {\"id\":\"chatcmpl-0001\",\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"你好\"}}],\"created\":1700000000}";
        UpstreamFrame f = UpstreamFrames.parse(line);
        assertNotNull(f);
        assertTrue(f.getPayload().contains("你好"));
        assertNull(f.getUsage());
        assertNull(f.getFinishReason());
    }

    @Test
    void parse_deepseekChunkWithFinishReason() {
        String line = "data: {\"id\":\"chatcmpl-9x\",\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}";
        UpstreamFrame f = UpstreamFrames.parse(line);
        assertNotNull(f);
        assertEquals("stop", f.getFinishReason());
        assertNull(f.getUsage());
    }

    @Test
    void parse_usageFrameWithEmptyChoices() {
        String line = "data: {\"id\":\"chatcmpl-9x\",\"choices\":[],\"usage\":{\"prompt_tokens\":11,\"completion_tokens\":9,\"total_tokens\":20}}";
        UpstreamFrame f = UpstreamFrames.parse(line);
        assertNotNull(f);
        assertNotNull(f.getUsage());
        assertEquals(20, f.getUsage().getIntValue("total_tokens"));
    }

    @Test
    void parse_doneFrame() {
        UpstreamFrame f = UpstreamFrames.parse("data: [DONE]");
        assertNotNull(f);
        assertTrue(f.isDone());
        assertEquals("[DONE]", f.getPayload());
    }

    @Test
    void parse_ignoresCommentBlankAndNonDataLines() {
        assertNull(UpstreamFrames.parse(""));
        assertNull(UpstreamFrames.parse(": keep-alive"));
        assertNull(UpstreamFrames.parse("event: ping"));
        assertNull(UpstreamFrames.parse(null));
    }

    @Test
    void parse_malformedJsonStillPassesPayload() {
        UpstreamFrame f = UpstreamFrames.parse("data: {not-json");
        assertNotNull(f, "解析失败也不丢透传帧");
        assertEquals("{not-json", f.getPayload());
    }
}

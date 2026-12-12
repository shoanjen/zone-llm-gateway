package com.zone.llmgateway.infrastructure.log;

import com.zone.llmgateway.domain.event.UsageRecorded;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.Logger;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

/**
 * 结构化发射器单测（通用接口日志库 common_log 十字段契约）：access 行字段集契约。
 * logger 经 ReflectionTestUtils 注入 mock（LoggerFactory 直用为 spec 登记豁免点，实例字段可注入）。
 */
class StructuredLogEmitterTest {

    private UsageRecorded event(int status, boolean stream) {
        return event(status, stream, stream ? "stream" : "sync");
    }

    private UsageRecorded event(int status, boolean stream, String callMode) {
        return UsageRecorded.builder()
                .traceId("01JTRACE").path("/v1/chat/completions").appId(7L).apiKeyId(3L).clientIp("127.0.0.1")
                .alias("glm-4-flash").routeId(2L).routeSource("KEY").channelId(5L)
                .upstreamModel("glm-4-flash")
                .httpStatus(status).gwCode(status < 400 ? null : "all_channels_failed")
                .promptTokens(9).completionTokens(3).totalTokens(12)
                .estimated(false).cost(BigDecimal.valueOf(0.5)).ttftMs(stream ? 45 : null)
                .latencyMs(120).retried(1)
                .attemptsJson("[{\"channel\":\"mock-01\",\"code\":\"ok\",\"costMs\":5}]")
                .summary("masked-summary").callMode(callMode).createdAt(LocalDateTime.now())
                .build();
    }

    /** 注入 mock logger（实例字段；每次测试都新建 emitter 实例，无需恢复） */
    private Logger swapped(StructuredLogEmitter emitter) {
        Logger mocked = mock(Logger.class);
        ReflectionTestUtils.setField(emitter, "log", mocked);
        return mocked;
    }

    @Test
    void emitAccess_shouldCarryCommonLogContractKeys() {
        StructuredLogEmitter emitter = new StructuredLogEmitter("zone-llm-gateway");
        Logger log = swapped(emitter);
        emitter.emitAccess(event(200, true));

        ArgumentCaptor<String> cap = ArgumentCaptor.forClass(String.class);
        verify(log, times(1)).info(cap.capture());
        com.alibaba.fastjson2.JSONObject line = com.alibaba.fastjson2.JSON.parseObject(cap.getValue());
        // common_log 十字段契约（显式列）
        assertEquals("zone-llm-gateway", line.getString("appName"));
        assertEquals("/v1/chat/completions", line.getString("path"));
        assertEquals("POST", line.getString("method"));
        assertEquals("200", line.getString("code"));
        assertEquals("01JTRACE", line.getString("traceId"));
        assertEquals("OK", line.getString("msg"));
        assertEquals("", line.getString("class"));
        // 旧三流模型键清零（logType/level/env 不再发射；message 更名 msg）
        assertFalse(line.containsKey("logType"));
        assertFalse(line.containsKey("level"));
        assertFalse(line.containsKey("env"));
        assertFalse(line.containsKey("message"));
        // 领域打点（Vector 归 attrs 的平铺键）
        assertEquals(7, line.getIntValue("appId"));
        assertEquals("glm-4-flash", line.getString("alias"));
        assertEquals(12, line.getIntValue("totalTokens"));
        assertTrue(line.getString("attempts").contains("mock-01"));
        assertEquals("masked-summary", line.getString("summary"));
        assertEquals("stream", line.getString("callMode")); // 取自事件的显式调用模式
    }

    @Test
    void emitAccess_failedCall_shouldCarryGwCodeInMsg() {
        StructuredLogEmitter emitter = new StructuredLogEmitter("zone-llm-gateway");
        Logger log = swapped(emitter);
        emitter.emitAccess(event(502, false));

        ArgumentCaptor<String> cap = ArgumentCaptor.forClass(String.class);
        verify(log, times(1)).warn(cap.capture()); // 失败行走 logger WARN（Grafana 错误率告警计数口径）
        com.alibaba.fastjson2.JSONObject line = com.alibaba.fastjson2.JSON.parseObject(cap.getValue());
        assertEquals("502", line.getString("code"));
        assertEquals("all_channels_failed", line.getString("msg"));
        assertEquals("sync", line.getString("callMode"));
        assertFalse(line.containsKey("exception"));
    }

    @Test
    void emitAccess_callMode_shouldComeFromEventNotTtft() {
        StructuredLogEmitter emitter = new StructuredLogEmitter("zone-llm-gateway");
        Logger log = swapped(emitter);
        // 首帧前失败的流式请求：没有 TTFT，但调用模式由发布方显式给出
        emitter.emitAccess(event(502, false, "stream"));

        ArgumentCaptor<String> cap = ArgumentCaptor.forClass(String.class);
        verify(log, times(1)).warn(cap.capture());
        com.alibaba.fastjson2.JSONObject line = com.alibaba.fastjson2.JSON.parseObject(cap.getValue());
        assertEquals("stream", line.getString("callMode"));
    }
}

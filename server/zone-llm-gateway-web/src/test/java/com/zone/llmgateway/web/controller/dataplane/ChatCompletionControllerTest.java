package com.zone.llmgateway.web.controller.dataplane;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.service.service.DataPlaneChatAppService;
import com.zone.llmgateway.service.service.DataPlaneStreamSink;
import com.zone.llmgateway.web.advice.DataPlaneExceptionHandler;
import com.zone.llmgateway.web.config.WebConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 数据面 chat 端点的响应装配（真实 Spring MVC 消息转换与异常处理链）：首帧前失败的错误体、
 * 流式成功时的响应头与帧写出。
 */
class ChatCompletionControllerTest {

    private final DataPlaneChatAppService appService = mock(DataPlaneChatAppService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        // 与生产一致的转换器装配（fastjson2 替换默认转换器）
        List<HttpMessageConverter<?>> converters = new ArrayList<>();
        new WebConfig(org.mockito.Mockito.mock(com.zone.llmgateway.service.service.ActorQueryService.class)).configureMessageConverters(converters);
        mvc = MockMvcBuilders.standaloneSetup(new ChatCompletionController(appService))
                .setControllerAdvice(new DataPlaneExceptionHandler())
                .addPlaceholderValue("llm-gateway.data-plane.path-prefix", "/v1")
                .setMessageConverters(converters.toArray(new HttpMessageConverter<?>[0]))
                .build();
    }

    private static String body(boolean stream) {
        return new JSONObject().fluentPut("model", "test-alias").fluentPut("stream", stream)
                .fluentPut("messages", new com.alibaba.fastjson2.JSONArray()).toJSONString();
    }

    private static void assertJsonError(MvcResult result, int status, String code) throws Exception {
        String content = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(status, result.getResponse().getStatus(),
                "status=" + result.getResponse().getStatus() + " resolvedException=" + result.getResolvedException() + " body=" + content);
        assertTrue(result.getResponse().getContentType().startsWith("application/json"),
                "Content-Type=" + result.getResponse().getContentType());
        JSONObject error = JSONObject.parseObject(content).getJSONObject("error");
        assertEquals(code, error.getString("code"));
        assertEquals("01T", error.getString("trace_id"));
    }

    @Test
    void streamRejectedBeforeFirstFrame_withEventStreamAccept_shouldReturnJsonErrorWithRealStatus() throws Exception {
        doThrow(new GatewayException(GatewayErrorCode.RATE_LIMITED, "rate limit exceeded", "01T"))
                .when(appService).chatStreaming(any(), any(), any());
        // 手写客户端常带 Accept: text/event-stream：错误体不应因内容协商失败被吞成 500
        MvcResult result = mvc.perform(post("/v1/chat/completions")
                .accept(MediaType.TEXT_EVENT_STREAM)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(true)))
                .andReturn();
        assertJsonError(result, 429, "rate_limit_exceeded");
    }

    @Test
    void nonStreamRejected_shouldReturnJsonErrorWithRealStatus() throws Exception {
        when(appService.chatOnce(any(), any()))
                .thenThrow(new GatewayException(GatewayErrorCode.INVALID_API_KEY, "Invalid API key provided", "01T"));
        assertJsonError(mvc.perform(post("/v1/chat/completions")
                .accept(MediaType.APPLICATION_JSON)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(false)))
                .andReturn(), 401, "invalid_api_key");
    }

    @Test
    void unexpectedFailure_shouldReturn500WithoutLeakingDetail() throws Exception {
        when(appService.chatOnce(any(), any())).thenThrow(new IllegalStateException("secret internal detail"));
        MvcResult result = mvc.perform(post("/v1/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(false)))
                .andReturn();
        assertEquals(500, result.getResponse().getStatus());
        String content = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(content.contains("internal_error"), content);
        assertTrue(!content.contains("secret internal detail"), "不应泄露内部异常文本: " + content);
    }

    @Test
    void streamSuccess_shouldCommitHeadersAtOpenAndWriteDataLines() throws Exception {
        doAnswer(inv -> {
            DataPlaneStreamSink sink = inv.getArgument(2);
            sink.open("01T");
            assertTrue(sink.onFrame("{\"a\":1}"));
            sink.onFrame("[DONE]");
            sink.close();
            return null;
        }).when(appService).chatStreaming(any(), any(), any());
        MvcResult result = mvc.perform(post("/v1/chat/completions")
                .accept(MediaType.TEXT_EVENT_STREAM)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(true)))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus());
        assertEquals("01T", result.getResponse().getHeader("X-Gw-Trace-Id"));
        assertTrue(result.getResponse().getContentType().startsWith("text/event-stream"),
                "Content-Type=" + result.getResponse().getContentType());
        assertEquals("no-cache", result.getResponse().getHeader("Cache-Control"));
        assertEquals("data: {\"a\":1}\n\ndata: [DONE]\n\n",
                result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }
}

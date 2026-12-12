package com.zone.llmgateway.web.controller.dataplane;

import com.zone.llmgateway.service.service.DataPlaneStreamSink;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 数据面流式适配：响应头在 open 时才提交（首帧前失败由异常处理器写出真实状态码）。
 */
class DataPlaneSseSinkTest {

    @Test
    void onFrame_beforeOpen_shouldWriteNothingAndReturnFalse() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        DataPlaneSseSink sink = new DataPlaneSseSink(response);
        assertFalse(sink.onFrame("{\"a\":1}"));
        assertEquals("", response.getContentAsString());
        assertFalse(response.containsHeader("X-Gw-Trace-Id"));
        assertFalse(response.containsHeader("Content-Type"));
    }

    @Test
    void open_shouldSetSseHeadersAndTraceId() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new DataPlaneSseSink(response).open("01T");
        assertEquals(200, response.getStatus());
        assertEquals("text/event-stream;charset=UTF-8", response.getContentType());
        assertEquals("no-cache", response.getHeader("Cache-Control"));
        assertEquals("no", response.getHeader("X-Accel-Buffering"));
        assertEquals("01T", response.getHeader("X-Gw-Trace-Id"));
    }

    @Test
    void frames_afterOpen_shouldBeWrittenAsDataLinesUntilClose() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        DataPlaneSseSink sink = new DataPlaneSseSink(response);
        sink.open("01T");
        assertTrue(sink.onFrame("{\"a\":1}"));
        assertTrue(sink.onFrame("[DONE]"));
        sink.close();
        sink.close();
        assertTrue(sink.onFrame("late"));
        assertEquals("data: {\"a\":1}\n\ndata: [DONE]\n\n", response.getContentAsString());
    }
}

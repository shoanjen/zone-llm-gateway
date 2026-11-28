package com.zone.llmgateway.web.controller.dataplane;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.service.request.DataPlaneChatCmd;
import com.zone.llmgateway.service.service.DataPlaneChatAppService;
import com.zone.middleware.common.util.JsonUtil;
import com.zone.middleware.common.util.ZoneIpUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.PrintWriter;

/**
 * 数据面 OpenAI 兼容端点（FR-01/09 / spec data-plane R1/R2/R5）。
 * 接入层职责=传输适配：头提取、响应头、PrintWriter 写出原语（OpenAI 字节契约在
 * DataPlaneSseSink）；认证后编排（摘要/治理/订阅接线/轮询/错误事件/并发释放）归
 * DataPlaneChatAppService（协议豁免边界=写出格式，不含编排逻辑）。
 */
@RestController
@RequestMapping("${llm-gateway.data-plane.path-prefix:/v1}")
@RequiredArgsConstructor
public class ChatCompletionController {

    private final DataPlaneChatAppService chatAppService;

    private static String clientIp(HttpServletRequest request) {
        return ZoneIpUtils.getClientIp(request);
    }

    @PostMapping(value = "/chat/completions", consumes = MediaType.APPLICATION_JSON_VALUE)
    public void chat(@RequestBody JSONObject body, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        DataPlaneChatCmd cmd = new DataPlaneChatCmd(request.getHeader("Authorization"), clientIp(request));
        if (Boolean.TRUE.equals(body.getBoolean("stream"))) {
            streamChat(cmd, body, response);
            return;
        }
        // 非流式：应用层全链（认证/摘要/治理/容灾/计量/释放），web 只做响应头与写出
        DataPlaneChatAppService.NonStreamChatResult result = chatAppService.chatOnce(cmd, body);
        response.setHeader("X-Gw-Trace-Id", result.traceId());
        response.setHeader("X-Gw-Channel", result.channelCode());
        response.setHeader("X-Gw-Retried", String.valueOf(result.retried()));
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(JsonUtil.toJson(result.body() == null ? new JSONObject() : result.body()));
        response.getWriter().flush();
    }

    private void streamChat(DataPlaneChatCmd cmd, JSONObject body, HttpServletResponse response) throws IOException {
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        PrintWriter writer = response.getWriter();
        writer.flush(); // 提交响应头
        chatAppService.chatStreaming(cmd, body, new DataPlaneSseSink(response, writer));
    }
}

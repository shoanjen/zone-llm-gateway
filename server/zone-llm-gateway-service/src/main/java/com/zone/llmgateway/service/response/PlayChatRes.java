package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

/**
 * Playground 非流式对话出参：OpenAI 兼容体 + 运行 meta（协议域 JSONObject 负载豁免，package-info 注明）。
 */
@Schema(description = "Playground 非流式对话出参")
public record PlayChatRes(
            @Schema(description = "OpenAI 兼容响应体") com.alibaba.fastjson2.JSONObject body,
            @Schema(description = "运行 meta（渠道/TTFT/tokens/retried）") Map<String, Object> meta) {
}

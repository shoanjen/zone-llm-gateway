package com.zone.llmgateway.service.response;

import java.util.Map;

/**
 * Playground 非流式对话出参：OpenAI 兼容体 + 运行 meta（协议域 JSONObject 负载豁免，package-info 注明）。
 */
public record PlayChatRes(com.alibaba.fastjson2.JSONObject body, Map<String, Object> meta) {
}

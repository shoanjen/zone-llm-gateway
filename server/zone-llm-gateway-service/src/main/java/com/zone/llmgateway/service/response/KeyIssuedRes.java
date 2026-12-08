package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "密钥签发出参（明文仅本次返回）")
public record KeyIssuedRes(
            @Schema(description = "密钥 id") Long id,
            @Schema(description = "密钥名称") String name,
            @Schema(description = "绑定路由 id") Long routeId,
            @Schema(description = "明文密钥（仅本次返回，sk-llm- 前缀）") String plaintext,
            @Schema(description = "掩码展示") String keyDisplay,
            @Schema(description = "归属人") String owner) {
}

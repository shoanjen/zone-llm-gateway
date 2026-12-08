package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "登录出参")
public record LoginRes(
            @Schema(description = "会话令牌（Zone-Auth-Token 用）") String token,
            @Schema(description = "用户名") String username) {
}

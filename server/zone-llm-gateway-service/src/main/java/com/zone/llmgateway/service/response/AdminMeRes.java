package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 当前管理员会话信息（GET /auth/me 白名单出参）。
 */
@Schema(description = "当前管理员会话信息")
public record AdminMeRes(
            @Schema(description = "管理员 uid") long uid,
            @Schema(description = "用户名") String username) {
}

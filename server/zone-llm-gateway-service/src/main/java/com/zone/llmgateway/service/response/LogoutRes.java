package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** 登出确认出参（会话吊销时间，ISO-8601）。 */
@Schema(description = "登出确认出参")
public record LogoutRes(
            @Schema(description = "吊销时间（ISO-8601）") String revokedAt) {
}

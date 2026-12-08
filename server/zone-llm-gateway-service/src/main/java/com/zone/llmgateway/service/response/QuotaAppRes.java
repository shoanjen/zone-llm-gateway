package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "应用配额用量出参")
public record QuotaAppRes(
            @Schema(description = "应用 id") Long appId,
            @Schema(description = "日已用 tokens") long dayUsed,
            @Schema(description = "月已用 tokens") long monUsed) {
}

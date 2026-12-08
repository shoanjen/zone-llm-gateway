package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** 批量标记确认出参（影响计数）。 */
@Schema(description = "批量标记确认出参")
public record MarkedRes(
            @Schema(description = "标记条数") long markedCount) {
}

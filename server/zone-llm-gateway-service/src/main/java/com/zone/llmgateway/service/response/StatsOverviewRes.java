package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "今日总览出参")
public record StatsOverviewRes(
            @Schema(description = "当日请求数") long requests,
            @Schema(description = "当日成功数") long success,
            @Schema(description = "当日 tokens") long tokens,
            @Schema(description = "当日成本（元）") java.math.BigDecimal cost) {
}

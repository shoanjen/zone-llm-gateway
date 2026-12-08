package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "趋势点出参")
public record TrendPointRes(
            @Schema(description = "日期（yyyy-MM-dd）") String date,
            @Schema(description = "请求数") int requests,
            @Schema(description = "tokens") long tokens,
            @Schema(description = "成本（元）") java.math.BigDecimal cost,
            @Schema(description = "错误数") long errors) {
}

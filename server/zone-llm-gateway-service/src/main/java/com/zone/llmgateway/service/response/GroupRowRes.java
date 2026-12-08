package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "统计分组行出参")
public record GroupRowRes(
            @Schema(description = "分组键") Object key,
            @Schema(description = "请求数") int requests,
            @Schema(description = "成功数") int success,
            @Schema(description = "输入 tokens") long promptTokens,
            @Schema(description = "输出 tokens") long completionTokens,
            @Schema(description = "总 tokens") long tokens,
            @Schema(description = "成本（元）") java.math.BigDecimal cost,
            @Schema(description = "平均耗时（毫秒）") double latencyAvgMs) {
}

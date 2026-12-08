package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "成本分组出参")
public record GroupedRes(
            @Schema(description = "成本合计（元）") java.math.BigDecimal total,
            @Schema(description = "分组明细行") java.util.List<GroupRowRes> rows) {
}

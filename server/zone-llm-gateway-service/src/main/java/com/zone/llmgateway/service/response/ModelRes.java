package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "渠道模型出参")
public record ModelRes(
            @Schema(description = "模型 id") Long id,
            @Schema(description = "渠道 id") Long channelId,
            @Schema(description = "上游模型名") String modelName,
            @Schema(description = "能力标签") String capability,
            @Schema(description = "上下文长度（tokens）") Integer contextLength,
            @Schema(description = "输入单价（元/百万 tokens）") java.math.BigDecimal priceIn,
            @Schema(description = "输出单价（元/百万 tokens）") java.math.BigDecimal priceOut,
            @Schema(description = "状态（1 启用 0 停用）") Integer status,
            @Schema(description = "是否启用") boolean enabled,
            @Schema(description = "备注") String remark) {
}

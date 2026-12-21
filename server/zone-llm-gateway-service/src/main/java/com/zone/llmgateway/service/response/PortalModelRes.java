package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 门户模型目录出参（与数据面 /v1/models 同源）。
 */
@Schema(description = "门户模型目录出参")
public record PortalModelRes(
            @Schema(description = "对外别名") String alias,
            @Schema(description = "显示名") String name,
            @Schema(description = "能力（chat/vision/embedding）") String capability,
            @Schema(description = "上下文长度") Integer contextLength) {
}

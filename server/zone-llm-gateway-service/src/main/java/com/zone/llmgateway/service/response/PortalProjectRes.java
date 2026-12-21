package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 门户项目出参（建钥选择器）。
 */
@Schema(description = "门户项目出参")
public record PortalProjectRes(
            @Schema(description = "项目 id") Long id,
            @Schema(description = "项目名") String name,
            @Schema(description = "团队名") String teamName) {
}

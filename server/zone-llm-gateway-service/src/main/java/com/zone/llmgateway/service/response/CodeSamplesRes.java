package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "接入代码片段出参")
public record CodeSamplesRes(
            @Schema(description = "curl 示例") String curl,
            @Schema(description = "Python 示例") String python,
            @Schema(description = "Node 示例") String node) {
}

package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 演示数据导入结果契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "演示数据导入结果")
public record DemoSeedRes(
        @Schema(description = "本次是否创建（demo- 厂商已存在则 false=跳过）") boolean created) {
}

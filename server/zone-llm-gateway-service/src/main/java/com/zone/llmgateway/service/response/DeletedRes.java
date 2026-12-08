package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** 删除确认出参（写端点出参非空：资源已删，返回标识+类型）。 */
@Schema(description = "删除确认出参")
public record DeletedRes(
            @Schema(description = "已删资源 id") Long id,
            @Schema(description = "资源类型") String resourceType) {
}

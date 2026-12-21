package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 身份源连通性探测回执（code=BIZ-7004 语义随 ok=false 返回）。
 */
@Schema(description = "身份源探测回执")
public record IdentitySourceTestRes(
            @Schema(description = "是否连通") boolean ok,
            @Schema(description = "说明") String message,
            @Schema(description = "失败时的错误码语义") String code) {
}

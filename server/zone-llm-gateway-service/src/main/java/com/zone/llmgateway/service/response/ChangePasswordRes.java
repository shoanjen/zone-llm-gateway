package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 本人改密回执。
 */
@Schema(description = "本人改密回执")
public record ChangePasswordRes(
            @Schema(description = "成员 id") Long id) {
}

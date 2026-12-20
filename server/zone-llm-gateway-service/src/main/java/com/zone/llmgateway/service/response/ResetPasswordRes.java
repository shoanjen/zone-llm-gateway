package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 重置密码回执（generatedPassword 仅在自动生成时返回一次，明文不落库不落日志）。
 */
@Schema(description = "重置密码回执")
public record ResetPasswordRes(
            @Schema(description = "成员 id") Long id,
            @Schema(description = "生成的随机口令（仅指定 newPassword 为空时返回一次）") String generatedPassword) {
}

package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 密钥移交回执。
 */
@Schema(description = "密钥移交回执")
public record TransferKeysRes(
            @Schema(description = "移交密钥数") int transferred) {
}

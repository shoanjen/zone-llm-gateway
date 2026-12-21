package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 身份源出参（凭据只出掩码）。
 */
@Schema(description = "身份源出参")
public record IdentitySourceRes(
            @Schema(description = "id") Long id,
            @Schema(description = "类型") String type,
            @Schema(description = "是否启用") boolean enabled,
            @Schema(description = "凭据是否已配置") boolean configured,
            @Schema(description = "凭据掩码") String credentialMasked,
            @Schema(description = "自动同步间隔（分钟）") int syncIntervalMinutes,
            @Schema(description = "最近同步时间") String lastSyncAt) {
}

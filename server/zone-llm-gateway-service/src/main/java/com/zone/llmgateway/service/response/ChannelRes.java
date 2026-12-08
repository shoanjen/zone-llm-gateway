package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "渠道出参")
public record ChannelRes(
            @Schema(description = "渠道 id") Long id,
            @Schema(description = "渠道编码") String code,
            @Schema(description = "渠道名称") String name,
            @Schema(description = "厂商编码") String provider,
            @Schema(description = "BaseURL") String baseUrl,
            @Schema(description = "超时（毫秒）") Integer timeoutMs,
            @Schema(description = "凭据模式（ENV_REF/ENCRYPTED/NONE）") String credentialMode,
            @Schema(description = "凭据引用") String credentialRef,
            @Schema(description = "凭据掩码") String credentialMasked,
            @Schema(description = "状态（1 启用 0 停用）") Integer status,
            @Schema(description = "扩展配置 JSON") String extra,
            @Schema(description = "创建时间") java.time.LocalDateTime createdAt,
            @Schema(description = "更新时间") java.time.LocalDateTime updatedAt,
            @Schema(description = "渠道下模型数") long modelCount) {
}

package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "厂商出参（不含 apiKey，永不回显）")
public record ProviderRes(
            @Schema(description = "厂商 id") Long id,
            @Schema(description = "厂商编码") String code,
            @Schema(description = "显示名称") String displayName,
            @Schema(description = "适配器名") String adapter,
            @Schema(description = "BaseURL") String baseUrl,
            @Schema(description = "API Key 环境变量名") String envKey,
            @Schema(description = "状态（1 启用 0 停用）") Integer status,
            @Schema(description = "是否启用") boolean enabled,
            @Schema(description = "备注") String remark,
            @Schema(description = "创建时间") java.time.LocalDateTime createdAt,
            @Schema(description = "更新时间") java.time.LocalDateTime updatedAt) {
}

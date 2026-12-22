package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "密钥出参")
public record ApiKeyRes(
            @Schema(description = "密钥 id") Long id,
            @Schema(description = "所属应用 id") Long appId,
            @Schema(description = "密钥名称") String name,
            @Schema(description = "掩码展示（前12…后4）") String keyDisplay,
            @Schema(description = "状态（1 启用 0 禁用）") Integer status,
            @Schema(description = "绑定路由 id（KEY 级覆盖）") Long routeId,
            @Schema(description = "绑定路由别名") String routeAlias,
            @Schema(description = "绑定路由名称") String routeName,
            @Schema(description = "归属人") String owner,
            @Schema(description = "过期时间") java.time.LocalDateTime expireAt,
            @Schema(description = "最近使用时间") java.time.LocalDateTime lastUsedAt,
            @Schema(description = "创建时间") java.time.LocalDateTime createdAt,
            @Schema(description = "归属成员 id（null=系统签发/存量手填）") Long ownerMemberId,
            @Schema(description = "归属展示（成员名优先，否则存量手填文本）") String ownerDisplay,
            @Schema(description = "签发人（操作成员 username）") String issuedBy,
            @Schema(description = "每分钟上限（null=不设限；批 3a）") Integer qpmLimit,
            @Schema(description = "并发上限（null=不设限；批 3a）") Integer concurrencyLimit,
            @Schema(description = "每日 token 上限（null=不设限；批 3a）") Long dailyTokenQuota) {
}

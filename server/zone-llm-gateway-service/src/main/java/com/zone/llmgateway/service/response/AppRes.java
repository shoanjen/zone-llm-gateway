package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "应用出参")
public record AppRes(
            @Schema(description = "应用 id") Long id,
            @Schema(description = "应用编码") String appCode,
            @Schema(description = "应用名称") String name,
            @Schema(description = "状态（1 启用 0 停用）") Integer status,
            @Schema(description = "QPM 限流") Integer qpmLimit,
            @Schema(description = "并发上限") Integer concurrencyLimit,
            @Schema(description = "日 token 配额") Long dailyTokenQuota,
            @Schema(description = "月 token 配额") Long monthlyTokenQuota,
            @Schema(description = "默认路由 id") Long defaultRouteId,
            @Schema(description = "默认路由别名") String defaultRouteAlias,
            @Schema(description = "默认路由名称") String defaultRouteName,
            @Schema(description = "密钥数量") Long keyCount,
            @Schema(description = "备注") String remark,
            @Schema(description = "归属团队 id") Long teamId,
            @Schema(description = "归属团队名称") String teamName,
            @Schema(description = "新密钥签发需审批（批 3b，默认 false）") boolean approvalKeyIssue,
            @Schema(description = "提额需审批（批 3b，默认 false）") boolean approvalQuotaIncrease) {
}

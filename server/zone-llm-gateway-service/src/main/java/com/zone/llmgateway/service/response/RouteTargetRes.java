package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "路由候选出参")
public record RouteTargetRes(
            @Schema(description = "候选 id") Long id,
            @Schema(description = "路由 id") Long routeId,
            @Schema(description = "渠道 id") Long channelId,
            @Schema(description = "渠道模型 id") Long modelId,
            @Schema(description = "优先级（小者先试）") Integer priority,
            @Schema(description = "加权随机权重") Integer weight,
            @Schema(description = "是否降级（1 是）") Integer degraded,
            @Schema(description = "渠道启用状态") Integer enabled) {
}

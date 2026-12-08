package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "路由出参")
public record RouteRes(
            @Schema(description = "路由 id") Long id,
            @Schema(description = "对外模型别名") String alias,
            @Schema(description = "路由名称") String name,
            @Schema(description = "容灾最大尝试数") Integer maxFailover,
            @Schema(description = "状态（1 启用 0 停用）") Integer status,
            @Schema(description = "备注") String remark,
            @Schema(description = "候选链") java.util.List<RouteTargetRes> targets,
            @Schema(description = "被引用计数（应用默认+密钥绑定）") Long refCount) {
}

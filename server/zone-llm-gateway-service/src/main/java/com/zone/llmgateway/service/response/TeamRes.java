package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "团队出参")
public record TeamRes(
            @Schema(description = "团队 id") Long id,
            @Schema(description = "团队编码") String code,
            @Schema(description = "团队名称") String name,
            @Schema(description = "状态（1 启用 0 停用）") Integer status,
            @Schema(description = "来源（LOCAL/FEISHU/WECOM/DINGTALK）") String source,
            @Schema(description = "成员数") long memberCount,
            @Schema(description = "项目数") long projectCount) {
}

package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
@Schema(description = "成员出参")
public record MemberRes(
            @Schema(description = "成员 id") Long id,
            @Schema(description = "登录账号") String username,
            @Schema(description = "姓名") String name,
            @Schema(description = "手机号") String phone,
            @Schema(description = "邮箱") String email,
            @Schema(description = "全局角色") String globalRole,
            @Schema(description = "状态（1 启用 0 停用）") Integer status,
            @Schema(description = "来源") String source,
            @Schema(description = "最近登录时间") String lastLoginAt,
            @Schema(description = "名下密钥数") long keyCount,
            @Schema(description = "团队归属") List<TeamRef> teams) {

    /**
     * 团队归属投影。
     */
    @Schema(description = "团队归属投影")
    public record TeamRef(
            @Schema(description = "团队 id") Long teamId,
            @Schema(description = "团队名称") String teamName,
            @Schema(description = "团队内角色") String teamRole) {
    }
}

package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 当前会话信息（GET /auth/me 白名单出参；批 2 扩展成员画像——存量 uid/username 字段原形保留）。
 */
@Schema(description = "当前会话信息（成员画像）")
public record AdminMeRes(
            @Schema(description = "成员 uid") long uid,
            @Schema(description = "用户名") String username,
            @Schema(description = "姓名（存量字段增量）") String name,
            @Schema(description = "全局角色（存量字段增量）") String globalRole,
            @Schema(description = "团队归属（存量字段增量）") List<TeamRef> teams) {

    /**
     * 团队归属投影（存量前端只读前两字段，向后兼容）。
     */
    @Schema(description = "团队归属投影")
    public record TeamRef(
            @Schema(description = "团队 id") Long teamId,
            @Schema(description = "团队名称") String teamName,
            @Schema(description = "团队内角色") String teamRole) {
    }
}

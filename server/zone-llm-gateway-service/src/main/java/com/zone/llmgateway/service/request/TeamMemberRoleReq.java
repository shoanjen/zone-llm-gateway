package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 团队成员角色设置请求（存在则更新、不存在则入队）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "团队成员角色设置请求")
public class TeamMemberRoleReq extends BaseRequest {

    @NotNull(message = "teamId 必填")
    @Schema(description = "团队 id")
    private Long teamId;

    @NotNull(message = "memberId 必填")
    @Schema(description = "成员 id")
    private Long memberId;

    @NotNull(message = "teamRole 必填")
    @Schema(description = "团队内角色（TEAM_ADMIN/MEMBER）")
    private String teamRole;
}

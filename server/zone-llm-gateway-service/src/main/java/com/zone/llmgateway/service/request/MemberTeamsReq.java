package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 成员团队归属全量重设请求（一人多团队；先删后插）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "成员团队归属全量重设请求")
public class MemberTeamsReq extends BaseRequest {

    @NotNull(message = "id 必填")
    @Schema(description = "成员 id")
    private Long id;

    @Schema(description = "目标归属集合（全量）")
    private List<Membership> memberships;

    /**
     * 单条团队归属（团队 id + 团队内角色）。
     */
    public record Membership(
            @Schema(description = "团队 id") Long teamId,
            @Schema(description = "团队内角色（TEAM_ADMIN/MEMBER）") String teamRole) {
    }
}

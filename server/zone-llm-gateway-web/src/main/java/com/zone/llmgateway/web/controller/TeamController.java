package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.web.audit.Audited;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.TeamMemberRoleReq;
import com.zone.llmgateway.service.request.TeamPageReq;
import com.zone.llmgateway.service.request.TeamUpsertReq;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.TeamRes;
import com.zone.llmgateway.service.service.TeamAdminService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 团队管理接入（US1）：动作式 POST + 签名鉴权链（requireLogin；RBAC 注解由 US3 统一矩阵补齐）。
 */
@Tag(name = "团队", description = "团队 CRUD 与成员角色（spec 003 contracts §4）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN})
@RequiredArgsConstructor
public class TeamController {

    private final TeamAdminService teamAdminService;

    /**
     * 团队分页：关键字命中编码/名称，带成员数/项目数计数。
     */
    @Operation(summary = "团队分页（关键字命中编码/名称）")
    @ZoneSignCheck(requireLogin = true)
    @PostMapping("/teams/page")
    public ZoneResult<PageRes<TeamRes>> page(@Valid @RequestBody TeamPageReq req) {
        return ZoneResult.ok(teamAdminService.page(req));
    }

    /**
     * 创建团队：编码唯一，创建后不可变。
     */
    @Operation(summary = "创建团队（编码唯一）")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/teams/create")
    @Audited(action = "create_team", resourceType = "team")
    public ZoneResult<TeamRes> create(@Valid @RequestBody TeamUpsertReq req) {
        return ZoneResult.ok(teamAdminService.create(req));
    }

    /**
     * 更新团队：部分更新语义，编码不可变。
     */
    @Operation(summary = "更新团队（部分更新，编码不可变）")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/teams/update")
    @Audited(action = "update_team", resourceType = "team")
    public ZoneResult<TeamRes> update(@Valid @RequestBody TeamUpsertReq req) {
        return ZoneResult.ok(teamAdminService.update(req));
    }

    /**
     * 删除团队：默认团队与仍有项目/成员的团队一律拒绝。
     */
    @Operation(summary = "删除团队（默认团队/有项目或成员拒绝）")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/teams/delete")
    @Audited(action = "delete_team", resourceType = "team")
    public ZoneResult<DeletedRes> delete(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(teamAdminService.delete(req));
    }

    /**
     * 设置团队成员角色：存在则更新，不存在则入队（一人多团队）。
     */
    @Operation(summary = "设置团队成员角色（TEAM_ADMIN/MEMBER）")
    @ZoneSignCheck(requireLogin = true)
    @PostMapping("/teams/set-member-role")
    @Audited(action = "set_team_member_role", resourceType = "team")
    public ZoneResult<TeamRes> setMemberRole(@Valid @RequestBody TeamMemberRoleReq req) {
        return ZoneResult.ok(teamAdminService.setMemberRole(req));
    }
}

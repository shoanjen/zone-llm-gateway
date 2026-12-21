package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.TeamMemberRoleReq;
import com.zone.llmgateway.service.request.TeamPageReq;
import com.zone.llmgateway.service.request.TeamUpsertReq;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.TeamRes;
import com.zone.llmgateway.service.service.TeamAdminService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 团队管理用例实现（US1）：编码唯一、默认团队与"有项目/有成员"删除守卫、
 * 团队成员角色 upsert；页内计数经分组查询批量富化（免逐行 N+1）。
 */
@Service
public class TeamAdminServiceImpl implements TeamAdminService {

    /** 默认团队编码（V3 种子/首管理员引导同值；删除守卫对象）。 */
    private static final String DEFAULT_TEAM_CODE = "default";

    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final AppRepository appRepository;

    public TeamAdminServiceImpl(TeamRepository teamRepository,
                                TeamMemberRepository teamMemberRepository,
                                AppRepository appRepository) {
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.appRepository = appRepository;
    }

    @Override
    public PageRes<TeamRes> page(TeamPageReq req) {
        return guard("page", () -> {
            PageResult<Team> result = teamRepository.page(
                    new PageQuery(req.getPage(), req.getSize(), req.getKeyword()));
            Map<Long, Long> memberCounts = teamMemberRepository.countByTeamGrouped();
            Map<Long, Long> projectCounts = appRepository.countByTeamGrouped();
            List<TeamRes> records = result.records().stream()
                    .map(t -> toRes(t,
                            memberCounts.getOrDefault(t.getId(), 0L),
                            projectCounts.getOrDefault(t.getId(), 0L)))
                    .toList();
            return new PageRes<>(records, result.total());
        });
    }

    @Override
    public TeamRes create(TeamUpsertReq req) {
        return guard("create", () -> {
            String code = req.getCode() == null ? "" : req.getCode().trim();
            String name = req.getName() == null ? "" : req.getName().trim();
            if (code.isEmpty()) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "团队编码必填");
            }
            if (name.isEmpty()) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "团队名称必填");
            }
            if (teamRepository.findByCode(code) != null) {
                throw new ZoneBusinessException(BusinessError.DATA_CONFLICT, "团队编码已存在: " + code);
            }
            Team team = new Team();
            team.setCode(code);
            team.setName(name);
            team.setStatus(req.getStatus() == null ? 1 : req.getStatus());
            team.setSource(Team.SOURCE_LOCAL);
            teamRepository.save(team);
            return toRes(team, 0L, 0L);
        });
    }

    @Override
    public TeamRes update(TeamUpsertReq req) {
        return guard("update", () -> {
            Team old = requireTeam(req.getId());
            Team patch = new Team();
            patch.setId(old.getId());
            patch.setCode(null); // 编码不可变
            patch.setName(req.getName());
            patch.setStatus(req.getStatus());
            teamRepository.update(patch);
            return toRes(teamRepository.findById(old.getId()),
                    teamMemberRepository.countByTeamGrouped().getOrDefault(old.getId(), 0L),
                    appRepository.countByTeamGrouped().getOrDefault(old.getId(), 0L));
        });
    }

    @Override
    public DeletedRes delete(IdReq req) {
        return guard("delete", () -> {
            Team team = requireTeam(req.getId());
            if (DEFAULT_TEAM_CODE.equals(team.getCode())) {
                throw new ZoneBusinessException(BusinessError.DATA_CONFLICT, "默认团队不可删除");
            }
            long projects = appRepository.countByTeam(team.getId());
            if (projects > 0) {
                throw new ZoneBusinessException(BusinessError.DATA_CONFLICT,
                        "团队下仍有 " + projects + " 个项目，请先迁移或删除项目");
            }
            long members = teamMemberRepository.countByTeam(team.getId());
            if (members > 0) {
                throw new ZoneBusinessException(BusinessError.DATA_CONFLICT,
                        "团队下仍有 " + members + " 名成员，请先移出成员");
            }
            teamRepository.delete(team.getId());
            return new DeletedRes(team.getId(), "team");
        });
    }

    @Override
    public TeamRes setMemberRole(TeamMemberRoleReq req) {
        return guard("setMemberRole", () -> {
            Team team = requireTeam(req.getTeamId());
            assertScope(team.getId());
            TeamMember membership = new TeamMember();
            membership.setTeamId(team.getId());
            membership.setMemberId(req.getMemberId());
            membership.setTeamRole(req.getTeamRole());
            teamMemberRepository.save(membership);
            return toRes(team,
                    teamMemberRepository.countByTeamGrouped().getOrDefault(team.getId(), 0L),
                    appRepository.countByTeamGrouped().getOrDefault(team.getId(), 0L));
        });
    }

    /** 团队范围守卫：系统路径旁路；团队管理员限管辖团队（US3）。 */
    private void assertScope(Long teamId) {
        ActorContext actor = ActorContextHolder.current();
        if (actor == null || actor.inScope(teamId)) {
            return;
        }
        throw new ZoneBusinessException(BusinessError.FORBIDDEN, "无权限操作该团队资源");
    }

    private Team requireTeam(Long id) {
        if (id == null) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "团队 id 必填");
        }
        Team team = teamRepository.findById(id);
        if (team == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "团队不存在: " + id);
        }
        return team;
    }

    private TeamRes toRes(Team t, long memberCount, long projectCount) {
        return new TeamRes(t.getId(), t.getCode(), t.getName(), t.getStatus(), t.getSource(),
                memberCount, projectCount);
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e.getMessage());
            throw e;
        }
    }
}

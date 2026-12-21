package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.service.response.AdminMeRes;
import com.zone.llmgateway.service.service.ActorQueryService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 操作者上下文解析实现（US3）：成员名册为角色事实来源——全局角色以会话快照优先、
 * 名册兜底；团队管理员归属即时读取（改归属即时生效）。
 */
@Service
public class ActorQueryServiceImpl implements ActorQueryService {

    private final MemberRepository memberRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamRepository teamRepository;

    public ActorQueryServiceImpl(MemberRepository memberRepository, TeamMemberRepository teamMemberRepository,
                                 TeamRepository teamRepository) {
        this.memberRepository = memberRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamRepository = teamRepository;
    }

    @Override
    public ActorContext resolve(AdminSession session) {
        if (session == null || session.userId() == null) {
            throw new ZoneBusinessException(BusinessError.UNAUTHORIZED, "未登录或会话已过期");
        }
        long memberId;
        try {
            memberId = Long.parseLong(session.userId());
        } catch (NumberFormatException e) {
            throw new ZoneBusinessException(BusinessError.UNAUTHORIZED, "会话载荷非法");
        }
        Member member = memberRepository.findById(memberId);
        if (member == null) {
            throw new ZoneBusinessException(BusinessError.UNAUTHORIZED, "账号不存在或已删除");
        }
        if (!member.isActive()) {
            throw new ZoneBusinessException(BusinessError.UNAUTHORIZED, "账号已停用，会话已失效");
        }
        String globalRole = session.globalRole() != null ? session.globalRole() : member.getGlobalRole();
        List<Long> managedTeams = new ArrayList<>();
        for (TeamMember tm : teamMemberRepository.listByMember(memberId)) {
            if (TeamMember.ROLE_TEAM_ADMIN.equals(tm.getTeamRole()) && tm.getTeamId() != null) {
                managedTeams.add(tm.getTeamId());
            }
        }
        return new ActorContext(memberId, member.getUsername(), globalRole, List.copyOf(managedTeams));
    }

    @Override
    public AdminMeRes meProfile(AdminSession session) {
        ActorContext actor = resolve(session);
        java.util.Map<Long, String> names = new java.util.HashMap<>();
        for (com.zone.llmgateway.domain.entity.Team t : teamRepository.findAll()) {
            names.put(t.getId(), t.getName());
        }
        List<AdminMeRes.TeamRef> teams = teamMemberRepository.listByMember(actor.memberId()).stream()
                .map(tm -> new AdminMeRes.TeamRef(tm.getTeamId(),
                        names.getOrDefault(tm.getTeamId(), null), tm.getTeamRole()))
                .toList();
        Member member = memberRepository.findById(actor.memberId());
        return new AdminMeRes(actor.memberId(), actor.username(),
                member == null ? null : member.getName(), actor.globalRole(), teams);
    }
}

package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwTeamMemberDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwTeamMemberMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwTeamMemberTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TeamMemberRepositoryImpl implements TeamMemberRepository {

    private final GwTeamMemberMapper mapper;

    @Override
    public List<TeamMember> listByMember(long memberId) {
        return mapper.selectList(new LambdaQueryWrapper<GwTeamMemberDO>()
                .eq(GwTeamMemberDO::getMemberId, memberId).orderByAsc(GwTeamMemberDO::getId))
                .stream().map(GwTeamMemberTranslator::toEntity).toList();
    }

    @Override
    public List<TeamMember> listAll() {
        return mapper.selectList(null).stream().map(GwTeamMemberTranslator::toEntity).toList();
    }

    @Override
    public List<TeamMember> listByTeam(long teamId) {
        return mapper.selectList(new LambdaQueryWrapper<GwTeamMemberDO>()
                .eq(GwTeamMemberDO::getTeamId, teamId).orderByAsc(GwTeamMemberDO::getId))
                .stream().map(GwTeamMemberTranslator::toEntity).toList();
    }

    @Override
    public long countByTeam(long teamId) {
        return mapper.selectCount(new LambdaQueryWrapper<GwTeamMemberDO>()
                .eq(GwTeamMemberDO::getTeamId, teamId));
    }

    @Override
    public java.util.Map<Long, Long> countByTeamGrouped() {
        return mapper.selectList(null).stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        GwTeamMemberDO::getTeamId, java.util.stream.Collectors.counting()));
    }

    @Override
    public void replaceForMember(long memberId, List<TeamMember> memberships) {
        mapper.delete(new LambdaQueryWrapper<GwTeamMemberDO>()
                .eq(GwTeamMemberDO::getMemberId, memberId));
        for (TeamMember membership : memberships) {
            GwTeamMemberDO row = GwTeamMemberTranslator.toDo(membership);
            row.setMemberId(memberId);
            mapper.insert(row);
        }
    }

    @Override
    public void save(TeamMember membership) {
        GwTeamMemberDO existing = mapper.selectOne(new LambdaQueryWrapper<GwTeamMemberDO>()
                .eq(GwTeamMemberDO::getTeamId, membership.getTeamId())
                .eq(GwTeamMemberDO::getMemberId, membership.getMemberId()));
        if (existing == null) {
            GwTeamMemberDO row = GwTeamMemberTranslator.toDo(membership);
            mapper.insert(row);
            membership.setId(row.getId());
        } else {
            GwTeamMemberDO patch = new GwTeamMemberDO();
            patch.setId(existing.getId());
            patch.setTeamRole(membership.getTeamRole());
            mapper.updateById(patch);
            membership.setId(existing.getId());
        }
    }
}

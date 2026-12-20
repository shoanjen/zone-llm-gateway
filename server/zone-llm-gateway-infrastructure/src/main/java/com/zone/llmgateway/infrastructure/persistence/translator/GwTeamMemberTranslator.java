package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwTeamMemberDO;

/**
 * DO ↔ 领域实体转换器：GwTeamMemberDO ↔ TeamMember。
 */
public final class GwTeamMemberTranslator {

    private GwTeamMemberTranslator() {
    }

    public static TeamMember toEntity(GwTeamMemberDO d) {
        if (d == null) return null;
        TeamMember e = new TeamMember();
        e.setId(d.getId());
        e.setTeamId(d.getTeamId());
        e.setMemberId(d.getMemberId());
        e.setTeamRole(d.getTeamRole());
        e.setCreatedAt(d.getCreatedAt());
        return e;
    }

    public static GwTeamMemberDO toDo(TeamMember e) {
        if (e == null) return null;
        GwTeamMemberDO d = new GwTeamMemberDO();
        d.setId(e.getId());
        d.setTeamId(e.getTeamId());
        d.setMemberId(e.getMemberId());
        d.setTeamRole(e.getTeamRole());
        d.setCreatedAt(e.getCreatedAt());
        return d;
    }
}

package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwTeamDO;

/**
 * DO ↔ 领域实体转换器：GwTeamDO ↔ Team。
 */
public final class GwTeamTranslator {

    private GwTeamTranslator() {
    }

    public static Team toEntity(GwTeamDO d) {
        if (d == null) return null;
        Team e = new Team();
        e.setId(d.getId());
        e.setCode(d.getCode());
        e.setName(d.getName());
        e.setStatus(d.getStatus());
        e.setSource(d.getSource());
        e.setExternalId(d.getExternalId());
        e.setBudgetLimit(d.getBudgetLimit());
        e.setBudgetAlertPct(d.getBudgetAlertPct());
        e.setBudgetHardStop(d.getBudgetHardStop());
        e.setCreatedAt(d.getCreatedAt());
        e.setUpdatedAt(d.getUpdatedAt());
        return e;
    }

    public static GwTeamDO toDo(Team e) {
        if (e == null) return null;
        GwTeamDO d = new GwTeamDO();
        d.setId(e.getId());
        d.setCode(e.getCode());
        d.setName(e.getName());
        d.setStatus(e.getStatus());
        d.setSource(e.getSource());
        d.setExternalId(e.getExternalId());
        d.setBudgetLimit(e.getBudgetLimit());
        d.setBudgetAlertPct(e.getBudgetAlertPct());
        d.setBudgetHardStop(e.getBudgetHardStop());
        d.setCreatedAt(e.getCreatedAt());
        d.setUpdatedAt(e.getUpdatedAt());
        return d;
    }
}

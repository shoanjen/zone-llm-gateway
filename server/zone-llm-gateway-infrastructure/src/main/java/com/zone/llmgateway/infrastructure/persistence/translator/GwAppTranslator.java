package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAppDO;

/**
 * DO ↔ 领域实体转换器：GwAppDO ↔ App（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwAppTranslator {

    private GwAppTranslator() {
    }

    public static App toEntity(GwAppDO d) {
        if (d == null) return null;
        App e = new App();
        e.setId(d.getId());
        e.setAppCode(d.getAppCode());
        e.setName(d.getName());
        e.setStatus(d.getStatus());
        e.setQpmLimit(d.getQpmLimit());
        e.setConcurrencyLimit(d.getConcurrencyLimit());
        e.setDailyTokenQuota(d.getDailyTokenQuota());
        e.setMonthlyTokenQuota(d.getMonthlyTokenQuota());
        e.setDefaultRouteId(d.getDefaultRouteId());
        e.setRemark(d.getRemark());
        e.setTeamId(d.getTeamId());
        e.setApprovalKeyIssue(d.getApprovalKeyIssue());
        e.setApprovalQuotaIncrease(d.getApprovalQuotaIncrease());
        e.setBudgetLimit(d.getBudgetLimit());
        e.setBudgetAlertPct(d.getBudgetAlertPct());
        e.setBudgetHardStop(d.getBudgetHardStop());
        e.setCreatedAt(d.getCreatedAt());
        e.setUpdatedAt(d.getUpdatedAt());
        return e;
    }

    public static GwAppDO toDo(App e) {
        if (e == null) return null;
        GwAppDO d = new GwAppDO();
        d.setId(e.getId());
        d.setAppCode(e.getAppCode());
        d.setName(e.getName());
        d.setStatus(e.getStatus());
        d.setQpmLimit(e.getQpmLimit());
        d.setConcurrencyLimit(e.getConcurrencyLimit());
        d.setDailyTokenQuota(e.getDailyTokenQuota());
        d.setMonthlyTokenQuota(e.getMonthlyTokenQuota());
        d.setDefaultRouteId(e.getDefaultRouteId());
        d.setRemark(e.getRemark());
        d.setTeamId(e.getTeamId());
        d.setApprovalKeyIssue(e.getApprovalKeyIssue());
        d.setApprovalQuotaIncrease(e.getApprovalQuotaIncrease());
        d.setBudgetLimit(e.getBudgetLimit());
        d.setBudgetAlertPct(e.getBudgetAlertPct());
        d.setBudgetHardStop(e.getBudgetHardStop());
        d.setCreatedAt(e.getCreatedAt());
        d.setUpdatedAt(e.getUpdatedAt());
        return d;
    }
}

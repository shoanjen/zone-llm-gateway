package com.zone.llmgateway.domain.entity;

import com.zone.llmgateway.domain.valueobject.BudgetRules;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 应用（限流/配额归属单位）。
 */
@Data
public class App {

    private Long id;

    private String appCode;
    private String name;
    /**
     * 1启用 0禁用
     */
    private Integer status;
    private Integer qpmLimit;
    private Integer concurrencyLimit;
    private Long dailyTokenQuota;
    private Long monthlyTokenQuota;
    /**
     * 应用默认路由链（NULL=未设置，走全局 alias 匹配）
     */
    private Long defaultRouteId;
    private String remark;
    /** 归属团队（默认团队由 V3 回填；NULL 仅迁移中间态） */
    private Long teamId;
    /** 批 3a 月度金额预算（元；NULL=未设） */
    private java.math.BigDecimal budgetLimit;
    /** 预警阈值百分比（1-100，缺省 80） */
    private Integer budgetAlertPct;
    /** 超预算硬停 1/0（开启须已设预算） */
    private Integer budgetHardStop;
    /** 批 3b：新密钥签发需审批 1/0（默认 0=即时签发，A1 基线） */
    private Integer approvalKeyIssue;
    /** 批 3b：配额/预算上调需审批 1/0（默认 0） */
    private Integer approvalQuotaIncrease;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 签发是否需审批（默认关＝存量即时语义，SC-002 红线）。 */
    public boolean requiresApprovalForKeyIssue() {
        return approvalKeyIssue != null && approvalKeyIssue == 1;
    }

    /** 提额是否需审批（默认关）。 */
    public boolean requiresApprovalForQuotaIncrease() {
        return approvalQuotaIncrease != null && approvalQuotaIncrease == 1;
    }

    /** 硬停开关是否开启（预算未设时恒 false）。 */
    public boolean isBudgetHardStop() {
        return budgetHardStop != null && budgetHardStop == 1;
    }

    /**
     * 预算状态灯（自然月已用成本对照预算；账期口径=日账成本快照，滞后≤1 分钟）。
     *
     * @param usedThisMonth 本月已用成本（元）
     * @return NONE/NORMAL/WATCH/OVER
     */
    public com.zone.llmgateway.domain.valueobject.BudgetState budgetStateOf(java.math.BigDecimal usedThisMonth) {
        return BudgetRules.stateOf(budgetLimit, budgetAlertPct, usedThisMonth);
    }

    /**
     * 硬停判定：已设预算 + 开关开启 + 本月成本越过预算才拦。
     *
     * @param usedThisMonth 本月已用成本（元）
     * @return true=应拒绝新调用
     */
    public boolean budgetBlocking(java.math.BigDecimal usedThisMonth) {
        return BudgetRules.blocking(budgetLimit, budgetHardStop, usedThisMonth);
    }

    // ===== 业务规则（自 AppController 提炼） =====

    public boolean isEnabled() {
        return status != null && status == 1;
    }

    public void disable() {
        this.status = 0;
    }

    public void enable() {
        this.status = 1;
    }

    /**
     * 应用级 QPM 限制（null=不限）。
     */
    public Integer qpmLimit() {
        return qpmLimit;
    }

    /**
     * 日配额（token 数，null=不限）。
     */
    public boolean withinDailyQuota(long usedTokens) {
        return dailyTokenQuota == null || usedTokens < dailyTokenQuota;
    }

    /**
     * 月配额（token 数，null=不限）。
     */
    public boolean withinMonthlyQuota(long usedTokens) {
        return monthlyTokenQuota == null || usedTokens < monthlyTokenQuota;
    }

    /**
     * 绑定应用默认路由：必须指向存在且启用的路由（route-app-binding spec R1）。
     */
    public void bindDefaultRoute(Route route) {
        if (route == null) {
            throw new IllegalStateException("route not found");
        }
        if (!route.isEnabled()) {
            throw new IllegalStateException("route not found or disabled: " + route.getId());
        }
        this.defaultRouteId = route.getId();
    }

    /**
     * 清除应用默认路由：该应用下未单独绑定的 Key 回到全局 alias 匹配。
     */
    public void clearDefaultRoute() {
        this.defaultRouteId = null;
    }
}

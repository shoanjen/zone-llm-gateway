package com.zone.llmgateway.domain.entity;

import com.zone.llmgateway.domain.valueobject.BudgetRules;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 团队（成员与项目的分组单位；同步团队 source+external_id 幂等锚点）。
 * 删除守卫（有项目/成员不可删）与默认团队保护由应用服务执行。
 */
@Data
public class Team {

    /** 来源：本地创建（同步不触碰）。 */
    public static final String SOURCE_LOCAL = "LOCAL";

    private Long id;

    private String code;
    private String name;
    /** 1启用 0停用（同步发现部门消失时置 0） */
    private Integer status;
    private String source;
    /** 外部部门稳定 id（LOCAL 为 NULL） */
    private String externalId;
    private LocalDateTime createdAt;
    /** 批 3a 月度金额预算（元；NULL=未设） */
    private java.math.BigDecimal budgetLimit;
    /** 预警阈值百分比（1-100，缺省 80） */
    private Integer budgetAlertPct;
    /** 超预算硬停 1/0 */
    private Integer budgetHardStop;
    private LocalDateTime updatedAt;

    // ===== 业务规则 =====
    /** 硬停开关是否开启（预算未设时恒 false）。 */
    public boolean isBudgetHardStop() {
        return budgetHardStop != null && budgetHardStop == 1;
    }

    /**
     * 预算状态灯（口径同项目层）。
     *
     * @param usedThisMonth 本月已用成本（元）
     * @return NONE/NORMAL/WATCH/OVER
     */
    public com.zone.llmgateway.domain.valueobject.BudgetState budgetStateOf(java.math.BigDecimal usedThisMonth) {
        return BudgetRules.stateOf(budgetLimit, budgetAlertPct, usedThisMonth);
    }

    /**
     * 硬停判定（同项目层）。
     *
     * @param usedThisMonth 本月已用成本（元）
     * @return true=应拒绝新调用
     */
    public boolean budgetBlocking(java.math.BigDecimal usedThisMonth) {
        return BudgetRules.blocking(budgetLimit, budgetHardStop, usedThisMonth);
    }

    public boolean isActive() {
        return status != null && status == 1;
    }

    public void disable() {
        this.status = 0;
    }

    public void enable() {
        this.status = 1;
    }
}

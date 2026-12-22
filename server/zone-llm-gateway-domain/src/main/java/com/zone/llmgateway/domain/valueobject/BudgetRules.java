package com.zone.llmgateway.domain.valueobject;

import java.math.BigDecimal;

/**
 * 预算状态与硬停判定规则（App/Team 共用，避免两实体分叉；domain 框架纯净）。
 */
public final class BudgetRules {

    /** 预警阈值缺省（%） */
    public static final int DEFAULT_ALERT_PCT = 80;

    private BudgetRules() {
    }

    /**
     * 三态灯：已用 ÷ 预算对照阈值；=100% 归触阈、&gt;100% 归超支。
     *
     * @param limit 预算金额（null=未设）
     * @param alertPct 阈值百分比（null/越界回退 80）
     * @param used 本月已用
     * @return 状态
     */
    public static BudgetState stateOf(BigDecimal limit, Integer alertPct, BigDecimal used) {
        if (limit == null || limit.compareTo(BigDecimal.ZERO) <= 0) {
            return BudgetState.NONE;
        }
        BigDecimal u = used == null ? BigDecimal.ZERO : used;
        int pct = alertPct == null || alertPct < 1 || alertPct > 100 ? DEFAULT_ALERT_PCT : alertPct;
        if (u.compareTo(limit) > 0) {
            return BudgetState.OVER;
        }
        // 触阈判定：used ≥ limit × pct%（整数放大比较，避免除法误差）
        if (u.multiply(BigDecimal.valueOf(100)).compareTo(limit.multiply(BigDecimal.valueOf(pct))) >= 0) {
            return BudgetState.WATCH;
        }
        return BudgetState.NORMAL;
    }

    /**
     * 硬停判定：预算已设 ∧ 开关开启 ∧ 已用 &gt; 预算。
     *
     * @param limit 预算金额
     * @param hardStop 开关（1=开）
     * @param used 本月已用
     * @return true=应拒绝
     */
    public static boolean blocking(BigDecimal limit, Integer hardStop, BigDecimal used) {
        return limit != null && limit.compareTo(BigDecimal.ZERO) > 0
                && hardStop != null && hardStop == 1
                && used != null && used.compareTo(limit) > 0;
    }
}

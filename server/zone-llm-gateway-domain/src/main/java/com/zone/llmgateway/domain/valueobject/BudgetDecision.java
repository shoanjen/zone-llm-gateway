package com.zone.llmgateway.domain.valueobject;

import java.math.BigDecimal;

/**
 * 预算硬停判定结论（批 3a D5）：null=放行；命中携带层级与金额供错误信息组装。
 *
 * @param layer      命中层级（APP=项目预算 / TEAM=团队预算）
 * @param targetName 命中对象名（错误信息点名，US3 场景 5 可区分）
 * @param used       本月已用（元）
 * @param limit      预算（元）
 */
public record BudgetDecision(String layer, String targetName, BigDecimal used, BigDecimal limit) {

    public static final String LAYER_APP = "APP";
    public static final String LAYER_TEAM = "TEAM";
}

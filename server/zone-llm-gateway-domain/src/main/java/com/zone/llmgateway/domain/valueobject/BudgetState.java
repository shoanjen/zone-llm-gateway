package com.zone.llmgateway.domain.valueobject;

/**
 * 预算三态状态灯（批 3a US3/D3）：站内状态化呈现，不外发通知流。
 */
public enum BudgetState {

    /** 未设预算 */
    NONE,
    /** 正常（已用 &lt; 阈值） */
    NORMAL,
    /** 触阈（≥ 阈值且 ≤ 100%） */
    WATCH,
    /** 超支（&gt; 100%；硬停开启时拒绝新调用） */
    OVER
}

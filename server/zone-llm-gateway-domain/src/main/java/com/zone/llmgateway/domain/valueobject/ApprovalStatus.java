package com.zone.llmgateway.domain.valueobject;

/**
 * 申请状态（批 3b 状态机）：PENDING 为唯一在途态，其余皆终态（pending_flag 置 NULL）。
 */
public enum ApprovalStatus {

    /** 待审批 */
    PENDING,
    /** 已通过（接入待领取/提额已生效） */
    APPROVED,
    /** 已驳回（带理由） */
    REJECTED,
    /** 已撤回（申请人） */
    CANCELLED,
    /** 已失效（接入批准后超领取窗口 / 项目不可用） */
    EXPIRED;

    /**
     * 是否终态（退出在途唯一约束）。
     *
     * @return true=终态
     */
    public boolean isTerminal() {
        return this != PENDING;
    }
}

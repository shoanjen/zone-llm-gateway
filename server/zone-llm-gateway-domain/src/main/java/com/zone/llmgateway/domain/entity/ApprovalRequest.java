package com.zone.llmgateway.domain.entity;

import com.zone.llmgateway.domain.valueobject.ApprovalStatus;
import com.zone.llmgateway.domain.valueobject.ApprovalType;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 准入/提额申请单（批 3b）：状态机实体。状态转移的原子性由仓储 CAS 保证（只允许 PENDING→目标一次成功），
 * 实体只做语义谓词（framework 纯净）。载荷 JSON 解析归 infra translator（JsonUtil 收口）。
 */
@Data
public class ApprovalRequest {

    private Long id;

    private ApprovalType type;
    private Long appId;
    /** 申请时项目团队快照（审批范围过滤；项目改归属不追改在途单） */
    private Long teamId;
    private Long applicantMemberId;
    private ApprovalStatus status;
    /** 载荷 Map（接入=签发参数；提额=field/currentValue/desiredValue/reason） */
    private java.util.Map<String, Object> payload;
    /** 提额目标字段冗余列（MONTHLY_QUOTA/DAILY_QUOTA/BUDGET）；接入 NULL */
    private String field;
    /** 在途=1，终态 NULL（部分唯一索引键） */
    private Integer pendingFlag;
    private Long approverMemberId;
    private LocalDateTime decidedAt;
    private String rejectReason;
    /** 接入批准后领取窗口；过期转 EXPIRED */
    private LocalDateTime claimExpireAt;
    /** 接入明文是否已领取 */
    private Integer claimed;
    private LocalDateTime createdAt;

    /**
     * 能否被批准/驳回（唯一在途态）。
     *
     * @return true=PENDING
     */
    public boolean canApprove() {
        return status == ApprovalStatus.PENDING;
    }

    /**
     * 申请人能否撤回（仅 PENDING）。
     *
     * @return true=PENDING
     */
    public boolean canCancel() {
        return status == ApprovalStatus.PENDING;
    }

    /**
     * 申请人能否领取明文：接入类型 + 已批准 + 未领取 + 窗口内。
     *
     * @return true=可领取（领取即签发）
     */
    public boolean canClaim() {
        return type == ApprovalType.KEY_ISSUE
                && status == ApprovalStatus.APPROVED
                && (claimed == null || claimed == 0)
                && claimExpireAt != null && claimExpireAt.isAfter(LocalDateTime.now());
    }

    /**
     * 是否终态。
     *
     * @return true=非 PENDING
     */
    public boolean isPending() {
        return status == ApprovalStatus.PENDING;
    }
}

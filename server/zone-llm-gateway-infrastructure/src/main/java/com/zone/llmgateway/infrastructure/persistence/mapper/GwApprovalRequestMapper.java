package com.zone.llmgateway.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApprovalRequestDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * GwApprovalRequestDO Mapper（MyBatis-Plus）；批 3b 状态机 CAS 转移原生 SQL。
 */
@Mapper
public interface GwApprovalRequestMapper extends BaseMapper<GwApprovalRequestDO> {

    /**
     * 审批决策 CAS：仅 PENDING 单可转移（并发双批只生效一次，批 3b D3）。
     *
     * @param id 申请 id
     * @param toStatus 目标状态（APPROVED/REJECTED）
     * @param approverMemberId 审批成员
     * @param decidedAt 决策时刻
     * @param rejectReason 驳回理由（批准 NULL）
     * @param claimExpireAt 接入领取窗口（提额 NULL）
     * @return 影响行数（1=本次决策生效，0=已被他人处理）
     */
    @Update("UPDATE gw_approval_request SET status=#{toStatus}, approver_member_id=#{approverMemberId}, "
            + "decided_at=#{decidedAt}, reject_reason=#{rejectReason}, claim_expire_at=#{claimExpireAt}, pending_flag=NULL "
            + "WHERE id=#{id} AND status='PENDING'")
    int casDecide(@Param("id") long id, @Param("toStatus") String toStatus,
                  @Param("approverMemberId") Long approverMemberId, @Param("decidedAt") LocalDateTime decidedAt,
                  @Param("rejectReason") String rejectReason, @Param("claimExpireAt") LocalDateTime claimExpireAt);

    /**
     * 申请人撤回 CAS（仅 PENDING→CANCELLED）。
     *
     * @param id 申请 id
     * @return 影响行数
     */
    @Update("UPDATE gw_approval_request SET status='CANCELLED', decided_at=#{decidedAt}, pending_flag=NULL "
            + "WHERE id=#{id} AND status='PENDING'")
    int casCancel(@Param("id") long id, @Param("decidedAt") LocalDateTime decidedAt);

    /**
     * 领取 CAS（仅 APPROVED 且未领取）：置 claimed=1。
     *
     * @param id 申请 id
     * @return 影响行数（0=并发已被领取/已过期判定）
     */
    @Update("UPDATE gw_approval_request SET claimed=1 WHERE id=#{id} AND status='APPROVED' AND claimed=0")
    int casClaim(@Param("id") long id);

    /**
     * 过期判定 CAS（APPROVED 且超领取窗口→EXPIRED）。
     *
     * @param now 当前时刻
     * @return 影响行数
     */
    @Update("UPDATE gw_approval_request SET status='EXPIRED', pending_flag=NULL "
            + "WHERE status='APPROVED' AND claimed=0 AND claim_expire_at IS NOT NULL AND claim_expire_at < #{now}")
    int expireOverdueClaims(@Param("now") LocalDateTime now);
}

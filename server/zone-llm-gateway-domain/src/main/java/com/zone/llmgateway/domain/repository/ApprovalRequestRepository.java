package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.ApprovalRequest;
import com.zone.llmgateway.domain.valueobject.ApprovalStatus;

import java.time.LocalDateTime;

/**
 * 申请单仓储（批 3b）：状态机转移全部 CAS 语义（仅 PENDING 可动，返回是否本次生效）。
 */
public interface ApprovalRequestRepository {

    /**
     * 新建申请（在途 pending_flag=1）。
     *
     * @param request 申请单
     * @return 带回写 id 的实体
     */
    ApprovalRequest save(ApprovalRequest request);

    /**
     * 按 id 取单。
     *
     * @param id 申请 id
     * @return 实体或 null
     */
    ApprovalRequest findById(long id);

    /**
     * 在途同型申请存在性（唯一约束 uk_pending 的业务前置读）。
     *
     * @param appId 项目 id
     * @param type 类型名
     * @param applicantMemberId 申请人
     * @param field 提额目标字段（KEY_ISSUE 传 null）
     * @return true=已有在途
     */
    boolean existsPending(long appId, String type, long applicantMemberId, String field);

    /**
     * 审批决策 CAS（PENDING→APPROVED/REJECTED；成功者返回 true 并由调用方执行生效动作）。
     *
     * @param id 申请 id
     * @param to 目标状态
     * @param approverMemberId 审批人
     * @param rejectReason 驳回理由（批准 null）
     * @param claimExpireAt 领取窗口（提额 null）
     * @return true=本次转移生效（影响 1 行）
     */
    boolean decide(long id, ApprovalStatus to, long approverMemberId, String rejectReason, LocalDateTime claimExpireAt);

    /**
     * 撤回 CAS（PENDING→CANCELLED）。
     *
     * @param id 申请 id
     * @return true=生效
     */
    boolean cancel(long id);

    /**
     * 领取 CAS（APPROVED 且 claimed=0 → claimed=1）。
     *
     * @param id 申请 id
     * @return true=本次领取生效
     */
    boolean claim(long id);

    /**
     * 范围分页（团队 null=全量）。
     *
     * @param query 查询对象
     * @return 分页结果
     */
    PageResult<ApprovalRequest> pageByScope(ApprovalQuery query);

    /**
     * 申请人视角分页。
     *
     * @param applicantMemberId 申请人
     * @param page 页码
     * @param size 每页
     * @return 分页结果（时间倒序）
     */
    PageResult<ApprovalRequest> pageByApplicant(long applicantMemberId, long page, long size);

    /**
     * 过期判定：APPROVED 且超领取窗口且未领取 → EXPIRED（定时调用）。
     *
     * @return 处理条数
     */
    int expireOverdueClaims();
}

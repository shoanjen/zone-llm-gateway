package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.request.ApprovalActReq;
import com.zone.llmgateway.service.request.ApprovalPageReq;
import com.zone.llmgateway.service.request.ApprovalRejectReq;
import com.zone.llmgateway.service.request.KeyIssueReq;
import com.zone.llmgateway.service.request.QuotaSubmitReq;
import com.zone.llmgateway.service.response.ApprovalRowRes;
import com.zone.llmgateway.service.response.KeyIssuedRes;

/**
 * 准入/提额审批用例（批 3b）：提交/批准/驳回/撤回/领取/分页/计数。状态机转移 CAS 幂等。
 */
public interface ApprovalService {

    /** 提交接入申请（门槛开启路径；载荷=签发参数快照）。 */
    ApprovalRowRes submitKeyIssue(KeyIssueReq req, long applicantId);

    /** 提交提额申请（现值服务端读取；仅上调）。 */
    ApprovalRowRes submitQuota(QuotaSubmitReq req, long applicantId);

    /** 批准（CAS；提额立即生效，接入进入待领取）。 */
    ApprovalRowRes approve(ApprovalActReq req, long approverId);

    /** 驳回（理由必填）。 */
    ApprovalRowRes reject(ApprovalRejectReq req, long approverId);

    /** 申请人撤回（仅 PENDING）。 */
    ApprovalRowRes cancel(ApprovalActReq req, long applicantId);

    /** 申请人领取明文（领取即签发，一次性）。 */
    KeyIssuedRes claim(ApprovalActReq req, long applicantId);

    /** 审批台分页（范围由调用方传 teamIds，null=全量）。 */
    /** 返回 web 契约 PageRes（接出层零触碰 domain PageResult——ArchUnit 规则3 方法调用级）。 */
    PageRes<ApprovalRowRes> page(ApprovalPageReq req, java.util.List<Long> scopeTeamIds);

    /** 我的申请分页。 */
    PageResult<ApprovalRowRes> pageMine(long applicantId, long page, long size);

    /** 待批计数（范围同上）。 */
    long pendingCount(java.util.List<Long> scopeTeamIds);
}

package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.KeyIssueReq;
import com.zone.llmgateway.service.request.PortalScope;
import com.zone.llmgateway.service.response.ApiKeyRes;
import com.zone.llmgateway.service.response.KeyIssuedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.PortalModelRes;
import com.zone.llmgateway.service.response.PortalOverviewRes;
import com.zone.llmgateway.service.response.PortalProjectRes;

import java.util.List;

/**
 * 成员自助门户用例契约（US5，FR-023~FR-026）：范围=本人密钥 + 本人所属团队的项目；
 * 平台管理员传 PortalScope(memberId, []) 仍只见本人密钥（全局视角走既有管理页）。
 */
public interface PortalAppService {

    /**
     * 门户概览：密钥数 + 本团队项目配额一览（用量数字随批 3 团队维度报表接入）。
     *
     * @param scope 操作者范围
     * @return 概览
     */
    PortalOverviewRes overview(PortalScope scope);

    /**
     * 门户可见密钥分页（本人归属或本团队项目下）。
     *
     * @param scope   操作者范围
     * @param page    页码
     * @param size    条数
     * @param keyword 密钥名模糊
     * @return 密钥页
     */
    PageRes<ApiKeyRes> keysPage(PortalScope scope, int page, int size, String keyword);

    /**
     * 自助签发密钥（projectId 须属本人团队 → 越权 BIZ-4003；owner=本人）。
     *
     * @param scope 操作者范围
     * @param req   签发参数（projectId 必填）
     * @return 明文一次性
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 越权（FORBIDDEN/BIZ-4003）或项目/路由不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    com.zone.llmgateway.service.response.IssueOutcomeRes issueKey(PortalScope scope, KeyIssueReq req);

    /** 批 3b：我的申请分页。 */
    com.zone.llmgateway.service.response.PageRes<com.zone.llmgateway.service.response.ApprovalRowRes> myApprovals(PortalScope scope, long page, long size);

    /** 批 3b：撤回本人待批申请。 */
    com.zone.llmgateway.service.response.ApprovalRowRes cancelApproval(PortalScope scope, com.zone.llmgateway.service.request.ApprovalActReq req);

    /** 批 3b：领取已批接入申请的明文（一次性）。 */
    com.zone.llmgateway.service.response.KeyIssuedRes claimApproval(PortalScope scope, com.zone.llmgateway.service.request.ApprovalActReq req);

    /**
     * 启停门户可见密钥（范围校验同 page）。
     *
     * @param scope  操作者范围
     * @param keyId  密钥 id
     * @param status 目标状态
     * @return 更新后的密钥
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 越权（FORBIDDEN/BIZ-4003）或密钥不存在（BIZ-4004）
     */
    ApiKeyRes keyStatus(PortalScope scope, long keyId, int status);

    /**
     * 删除门户可见密钥。
     *
     * @param scope 操作者范围
     * @param keyId 密钥 id
     * @return 删除回执
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 越权（FORBIDDEN/BIZ-4003）或密钥不存在（BIZ-4004）
     */
    com.zone.llmgateway.service.response.DeletedRes keyDelete(PortalScope scope, long keyId);

    /**
     * 可用模型目录（与数据面 /v1/models 数据源一致，FR-026）。
     *
     * @return 模型目录行
     */
    List<PortalModelRes> models();

    /**
     * 本人所属团队下的启用项目（建钥选择器）。
     *
     * @param scope 操作者范围
     * @return 项目列表
     */
    List<PortalProjectRes> projects(PortalScope scope);
}

package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.TeamMemberRoleReq;
import com.zone.llmgateway.service.request.TeamPageReq;
import com.zone.llmgateway.service.request.TeamUpsertReq;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.TeamRes;

/**
 * 团队管理用例契约（US1 团队与项目地基；接口与实现分离，出参一律 Res）。
 */
public interface TeamAdminService {

    /**
     * 团队分页（keyword 模糊命中编码/名称，带成员数/项目数计数）。
     *
     * @param req 分页参数
     * @return 团队页
     */
    PageRes<TeamRes> page(TeamPageReq req);

    /**
     * 创建团队（编码唯一，创建后编码不可变）。
     *
     * @param req 团队基线（code/name 必填）
     * @return 创建后的团队
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 编码已存在（DATA_CONFLICT/BIZ-4005）
     */
    TeamRes create(TeamUpsertReq req);

    /**
     * 更新团队（部分更新语义；编码不可变）。
     *
     * @param req 团队基线（id 必填）
     * @return 更新后的团队
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 团队不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    TeamRes update(TeamUpsertReq req);

    /**
     * 删除团队：默认团队与仍有项目/成员的团队一律拒绝（FR-006）。
     *
     * @param req 单 id 请求
     * @return 删除回执
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 默认团队/仍有项目或成员（DATA_CONFLICT/BIZ-4005）或团队不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    DeletedRes delete(IdReq req);

    /**
     * 设置团队成员角色（存在则更新，不存在则入队；一人多团队语义，FR-004）。
     *
     * @param req 关系与角色
     * @return 更新后的团队
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 团队不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    TeamRes setMemberRole(TeamMemberRoleReq req);
}

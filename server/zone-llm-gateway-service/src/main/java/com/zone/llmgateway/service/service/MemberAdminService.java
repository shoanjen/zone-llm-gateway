package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.BindIdentityReq;
import com.zone.llmgateway.service.request.ChangePasswordReq;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.MemberPageReq;
import com.zone.llmgateway.service.request.MemberStatusReq;
import com.zone.llmgateway.service.request.MemberTeamsReq;
import com.zone.llmgateway.service.request.MemberUpsertReq;
import com.zone.llmgateway.service.request.ResetPasswordReq;
import com.zone.llmgateway.service.request.TransferKeysReq;
import com.zone.llmgateway.service.request.UnbindIdentityReq;
import com.zone.llmgateway.service.response.ChangePasswordRes;
import com.zone.llmgateway.service.response.MemberDetailRes;
import com.zone.llmgateway.service.response.MemberRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.ResetPasswordRes;
import com.zone.llmgateway.service.response.TransferKeysRes;

/**
 * 成员名册用例契约（US2；只停用不物理删除，历史可追溯——FR-011）。
 */
public interface MemberAdminService {

    /**
     * 成员分页（keyword 模糊命中账号/姓名/手机号/邮箱，带团队归属与密钥计数）。
     *
     * @param req 分页参数
     * @return 成员页
     */
    PageRes<MemberRes> page(MemberPageReq req);

    /**
     * 成员详情（含登录身份清单）。
     *
     * @param req 单 id 请求
     * @return 成员详情
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 成员不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    MemberDetailRes detail(IdReq req);

    /**
     * 创建成员（本地账号：BCrypt；手机号/邮箱名册内唯一）。
     *
     * @param req 成员基线（username/name/password 必填）
     * @return 创建后的成员
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 账号/手机号/邮箱冲突（DATA_CONFLICT/BIZ-4005）或参数不合法（PARAM_INVALID/BIZ-4001）
     */
    MemberRes create(MemberUpsertReq req);

    /**
     * 更新成员（部分更新语义；账号不可改；最后平台管理员降级守卫）。
     *
     * @param req 成员基线（id 必填）
     * @return 更新后的成员
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 成员不存在（DATA_NOT_FOUND/BIZ-4004）、冲突（DATA_CONFLICT/BIZ-4005）或最后平台管理员（BIZ-7005）
     */
    MemberRes update(MemberUpsertReq req);

    /**
     * 启停成员：停用级联停用其全部密钥并吊销会话（秒级）；启用不自动恢复密钥。
     *
     * @param req 启停请求
     * @return 更新后的成员
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 最后平台管理员（BIZ-7005）或成员不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    MemberRes status(MemberStatusReq req);

    /**
     * 全量重设成员团队归属（一人多团队；先删后插）。
     *
     * @param req 归属集合
     * @return 更新后的成员
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 成员或团队不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    MemberRes teams(MemberTeamsReq req);

    /**
     * 密钥移交：from 名下全部密钥归 to；历史用量保留原归属（FR-009）。
     *
     * @param req 移交双方
     * @return 移交计数
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 成员不存在/停用（DATA_NOT_FOUND/BIZ-4004、DATA_CONFLICT/BIZ-4005）
     */
    TransferKeysRes transferKeys(TransferKeysReq req);

    /**
     * 重置密码：newPassword 缺省=生成随机口令（明文一次性返回）；重置后吊销该成员全部会话。
     *
     * @param req 重置请求
     * @return 回执（含生成口令时）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 成员不存在（DATA_NOT_FOUND/BIZ-4004）或参数不合法（PARAM_INVALID/BIZ-4001）
     */
    ResetPasswordRes resetPassword(ResetPasswordReq req);

    /**
     * 本人改密：校验原密码；改后吊销本人全部其他会话。
     *
     * @param memberId 本人成员 id（接入层自会话解析）
     * @param req      改密请求
     * @return 回执
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 原密码不正确（PARAM_INVALID/BIZ-4001）
     */
    ChangePasswordRes changePassword(long memberId, ChangePasswordReq req);

    /**
     * 手动绑定外部登录身份（(source, externalId) 被占用则冲突；LOCAL 不受支持）。
     *
     * @param memberId 成员 id
     * @param source   外部身份源
     * @param externalId 外部用户稳定 id
     * @param displayName 外部侧姓名快照（可空）
     * @return 更新后的成员
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 来源不支持/占用冲突（DATA_CONFLICT/BIZ-4005）
     */
    MemberRes bindIdentity(long memberId, String source, String externalId, String displayName);

    /**
     * 解绑登录身份（仅可解绑本人名册内归属校验通过的身份）。
     *
     * @param memberId   成员 id
     * @param identityId 登录身份 id
     * @return 更新后的成员
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 身份不存在或不属于该成员（DATA_NOT_FOUND/BIZ-4004）
     */
    MemberRes unbindIdentity(long memberId, long identityId);

    /**
     * 成员所属团队 id 集合（门户范围解析；含全部角色归属）。
     *
     * @param memberId 成员 id
     * @return 团队 id 集合
     */
    java.util.List<Long> memberTeamIds(long memberId);
}

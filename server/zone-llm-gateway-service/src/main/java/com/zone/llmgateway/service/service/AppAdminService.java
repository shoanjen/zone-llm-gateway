package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.*;
import com.zone.llmgateway.service.response.ApiKeyRes;
import com.zone.llmgateway.service.response.AppRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.IssueOutcomeRes;
import com.zone.llmgateway.service.response.KeyIssuedRes;
import com.zone.llmgateway.service.response.PageRes;

/**
 * AppAdminService 用例契约（接口与实现分离：接口在本包、实现在 .impl 子包，对齐模板手册 §5.3）。
 * 出参一律 Res（模板 §5.4：实体不出应用层）。
 */
public interface AppAdminService {

    /**
     * 应用分页：keyword 匹配 name/appCode，按创建倒序。
     *
     * @param req 分页与过滤参数
     * @return 应用页（含密钥计数与默认路由投影）
     */
    PageRes<AppRes> page(AppPageReq req);

    /**
     * 创建应用：登记限流/配额基线，可同时绑定默认路由。
     *
     * @param req 应用基线（appCode 创建必填）
     * @return 创建后的应用
     * @throws com.zone.middleware.common.exception.ZoneBusinessException appCode 已存在（DATA_CONFLICT/BIZ-4005）或默认路由不存在（ROUTE_NOT_FOUND/BIZ-7001）
     */
    AppRes create(AppUpsertReq req);

    /**
     * 更新应用：部分更新语义（null 字段保持原值，appCode 不可改）。
     *
     * @param req 应用基线（id 必填）
     * @return 更新后的应用
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 应用不存在（DATA_NOT_FOUND/BIZ-4004）或 appCode 冲突（DATA_CONFLICT/BIZ-4005）
     */
    AppRes update(AppUpsertReq req);

    /**
     * 删除应用：连同其密钥一并失效。
     *
     * @param req 目标应用 id
     * @return 删除确认（id + resourceType）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 应用不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    DeletedRes delete(IdReq req);

    /**
     * 设置应用默认路由（三层路由解析的 APP 级；routeId=null 清除）。
     *
     * @param req 应用 id 与路由 id
     * @return 更新后的应用
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 应用/路由不存在（DATA_NOT_FOUND/BIZ-4004 或 ROUTE_NOT_FOUND/BIZ-7001）
     */
    AppRes setDefaultRoute(AppDefaultRouteReq req);

    /**
     * 密钥分页：keyword 匹配名称/掩码前缀/归属人，status 过滤，签发时间倒序。
     *
     * @param req 分页与过滤参数（appId 必填）
     * @return 密钥页（掩码展示）
     */
    PageRes<ApiKeyRes> keys(KeyPageReq req);

    /**
     * 签发密钥：明文一次性返回并直写凭据文件（此后仅存哈希与掩码）。
     *
     * @param req 签发参数（appId 必填；owner/routeId/expireAt 可选）
     * @return 含一次性明文的签发出参
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 应用不存在（DATA_NOT_FOUND/BIZ-4004）或路由不可用（ROUTE_NOT_FOUND/BIZ-7001）
     */
    IssueOutcomeRes issueKey(KeyIssueReq req);

    /**
     * 设置密钥级路由覆盖（三层解析 KEY 级；routeId=null 清除）。
     *
     * @param req 密钥 id 与路由 id
     * @return 更新后的密钥
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 密钥/路由不存在（DATA_NOT_FOUND/BIZ-4004 或 ROUTE_NOT_FOUND/BIZ-7001）
     */
    ApiKeyRes setKeyRoute(KeyRouteReq req);

    /**
     * 补录密钥归属人：仅 owner 为空的密钥生效（防 Key 借用）。
     *
     * @param req 密钥 id 与归属人
     * @return 更新后的密钥
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 密钥不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    ApiKeyRes setKeyOwner(KeyOwnerReq req);

    /**
     * 启停密钥：禁用即时生效（数据面调用即 401）。
     *
     * @param req 密钥 id 与目标状态
     * @return 更新后的密钥
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 密钥不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    ApiKeyRes setKeyStatus(KeyStatusReq req);

    /**
     * 批 3a：保存密钥公平使用限额（null=清除；签发亦可带限额）。
     *
     * @param req 密钥 id + 三限额
     * @return 保存后回显
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 限额非法（BIZ-7009）、不存在（BIZ-4004）或越权（BIZ-4003）
     */
    ApiKeyRes setKeyLimit(KeyLimitReq req);

    /**
     * 批 3b US3：设置项目审批门槛（null=保持现值；即时生效，在途申请不受影响）。
     *
     * @param req 项目 id + 两开关
     * @return 门槛回显
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 越权（BIZ-4003）或不存在（BIZ-4004）
     */
    com.zone.llmgateway.service.response.AppApprovalPolicyRes setApprovalPolicy(AppApprovalPolicyReq req);

    /**
     * 删除密钥：立即失效并清理凭据缓存。
     *
     * @param req 目标密钥 id
     * @return 删除确认（id + resourceType）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 密钥不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    DeletedRes deleteKey(IdReq req);
}

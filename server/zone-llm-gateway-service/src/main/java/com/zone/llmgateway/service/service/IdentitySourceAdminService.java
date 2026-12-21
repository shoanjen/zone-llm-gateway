package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.IdentitySourceSaveReq;
import com.zone.llmgateway.service.request.IdentitySourceStatusReq;
import com.zone.llmgateway.service.response.IdentitySourceRes;
import com.zone.llmgateway.service.response.IdentitySourceTestRes;
import com.zone.llmgateway.service.response.PublicSourceRes;

import java.util.List;

/**
 * 身份源配置用例契约（US4/US6；凭据 AES-GCM 密文落库，明文仅服务层内存流转）。
 */
public interface IdentitySourceAdminService {

    /**
     * 全部身份源配置（凭据只出掩码）。
     *
     * @return 配置列表
     */
    List<IdentitySourceRes> page();

    /**
     * 保存身份源（upsert by type；credential 传空保持现值；保存后连通性测试失败 BIZ-7004，可 skipTest）。
     *
     * @param req 保存请求
     * @return 保存后的配置
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 类型非法（PARAM_INVALID/BIZ-4001）或连通失败（IDENTITY_SOURCE_UNAVAILABLE/BIZ-7004）
     */
    IdentitySourceRes save(IdentitySourceSaveReq req);

    /**
     * 启停身份源（即时生效）。
     *
     * @param req 启停请求
     * @return 更新后的配置
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 配置不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    IdentitySourceRes status(IdentitySourceStatusReq req);

    /**
     * 连通性/凭据探测（无适配器或凭据缺失=不可用 BIZ-7004 语义）。
     *
     * @param type 身份源类型
     * @return 探测回执
     */
    IdentitySourceTestRes test(String type);

    /**
     * 已启用身份源类型清单（登录页/向导公开面，不含任何凭据信息）。
     *
     * @return 类型常量列表
     */
    List<String> enabledTypes();

    /**
     * 已启用身份源公开清单（US7/T061：含后端拼装的授权页 URL；配置不全时 authorizeUrl 空串）。
     *
     * @return 类型 + 授权页 URL 列表
     */
    List<PublicSourceRes> enabledSources();
}

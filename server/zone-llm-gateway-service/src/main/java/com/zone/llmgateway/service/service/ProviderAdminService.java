package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.ProviderPageReq;
import com.zone.llmgateway.service.request.ProviderReq;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.ProviderRes;

/**
 * ProviderAdminService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface ProviderAdminService {

    /**
     * 厂商分页：keyword 匹配显示名称/编码/适配器/base_url。
     *
     * @param req 分页与过滤参数
     * @return 厂商页（不含 apiKey，永不回显）
     */
    PageRes<ProviderRes> page(ProviderPageReq req);

    /**
     * 创建厂商：登记名称/适配器/API Key（明文直写根 .env 后丢弃，免重启生效）。
     *
     * @param req 厂商配置
     * @return 创建后的厂商
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 编码已存在（DATA_CONFLICT/BIZ-4005）或适配器非法（PARAM_INVALID/BIZ-4001）
     */
    ProviderRes create(ProviderReq req);

    /**
     * 更新厂商：修改名称/适配器/换绑 API Key（响应不含 apiKey）。
     *
     * @param req 厂商配置（id 必填）
     * @return 更新后的厂商
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 厂商不存在（DATA_NOT_FOUND/BIZ-4004）、编码冲突（DATA_CONFLICT/BIZ-4005）或适配器非法（PARAM_INVALID/BIZ-4001）
     */
    ProviderRes update(ProviderReq req);

    /**
     * 删除厂商：被渠道引用时不可删（先解除渠道引用）。
     *
     * @param req 目标厂商 id
     * @return 删除确认（id + resourceType）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 厂商不存在（DATA_NOT_FOUND/BIZ-4004）或仍被渠道引用（DATA_CONFLICT/BIZ-4005）
     */
    DeletedRes delete(IdReq req);
}

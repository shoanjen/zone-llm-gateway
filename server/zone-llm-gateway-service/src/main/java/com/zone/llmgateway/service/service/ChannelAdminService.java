package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.*;
import com.zone.llmgateway.service.response.ChannelRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.ModelRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.ProbeRes;

import java.util.List;

/**
 * ChannelAdminService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface ChannelAdminService {

    /**
     * 渠道分页：keyword 匹配 code/name/provider/base_url 与渠道下模型名。
     *
     * @param req 分页与过滤参数
     * @return 渠道页（凭据仅掩码）
     */
    PageRes<ChannelRes> page(ChannelPageReq req);

    /**
     * 创建渠道：登记 baseUrl/凭据模式/适配器（ENCRYPTED 明文仅入参）。
     *
     * @param req 渠道配置
     * @return 创建后的渠道
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 渠道编码已存在（DATA_CONFLICT/BIZ-4005）
     */
    ChannelRes create(ChannelUpsertReq req);

    /**
     * 更新渠道：修改连接与凭据信息（免重启换 key 走 ENV_REF/根 .env）。
     *
     * @param req 渠道配置（id 必填）
     * @return 更新后的渠道
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 渠道不存在（DATA_NOT_FOUND/BIZ-4004）或编码冲突（DATA_CONFLICT/BIZ-4005）
     */
    ChannelRes update(ChannelUpsertReq req);

    /**
     * 删除渠道：候选链引用须先解除。
     *
     * @param req 目标渠道 id
     * @return 删除确认（id + resourceType）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 渠道不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    DeletedRes delete(IdReq req);

    /**
     * 克隆渠道：复制既有配置生成新渠道（编码自动派生）。
     *
     * @param req 源渠道 id
     * @return 克隆出的渠道
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 源渠道不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    ChannelRes clone(IdReq req);

    /**
     * 批量探活：对渠道真实调用上游测活（ids 缺省=全部），结果即时返回。
     *
     * @param req 渠道 id 列表（可空=全部）
     * @return 逐渠道探活结果（在线/时延/原因）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 指定渠道不存在（PARAM_INVALID/BIZ-4001）
     */
    List<ProbeRes> probeBatch(ProbeReq req);

    /**
     * 渠道模型列表：指定渠道可用模型与单价投影。
     *
     * @param channelId 渠道 id
     * @return 模型列表
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 渠道不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    List<ModelRes> models(Long channelId);

    /**
     * 模型分页：模型工作台数据源（keyword 模型名模糊、capability 精确过滤）。
     *
     * @param req 分页与过滤参数（channelId 必填）
     * @return 模型页
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 渠道不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    PageRes<ModelRes> pageModels(ModelsPageReq req);

    /**
     * 创建渠道模型：登记模型名/能力/进出单价（元/百万 tokens）。
     *
     * @param req 模型配置（channelId 必填）
     * @return 创建后的模型
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 渠道不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    ModelRes createModel(ModelUpsertReq req);

    /**
     * 更新渠道模型：修改能力与单价（计量按事件时刻快照，调价不追溯）。
     *
     * @param req 模型配置（id 必填）
     * @return 更新后的模型
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 模型不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    ModelRes updateModel(ModelUpsertReq req);

    /**
     * 删除渠道模型：候选链引用须先解除（历史统计不受影响）。
     *
     * @param req 目标模型 id
     * @return 删除确认（id + resourceType）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 模型不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    DeletedRes deleteModel(IdReq req);
}

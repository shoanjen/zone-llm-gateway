package com.zone.llmgateway.service.service;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.service.request.DataPlaneAuthCmd;

/**
 * 数据面模型清单用例契约（FR-02 / spec data-plane R3）：仅暴露启用别名，不暴露渠道内部细节。
 * 接口与实现分离：接口在本包、实现在 .impl 子包（对齐模板手册 §5.3）。
 */
public interface ModelQueryService {

    /**
     * OpenAI 兼容模型清单（{"object":"list","data":[...]}；鉴权在服务内完成）。
     *
     * @param cmd 鉴权命令（Bearer 原文/客户端 IP）
     * @return OpenAI models 列表负载
     * @throws com.zone.llmgateway.domain.GatewayException 密钥无效（invalid_api_key/401）
     */
    JSONObject listModels(DataPlaneAuthCmd cmd);

    /**
     * 单模型详情（OpenAI 兼容 model 对象；别名不存在抛 ROUTE_NOT_FOUND）。
     *
     * @param cmd 鉴权命令（alias 为目标别名）
     * @return OpenAI model 对象负载
     * @throws com.zone.llmgateway.domain.GatewayException 别名不存在（model_not_found/404）
     */
    JSONObject modelDetail(DataPlaneAuthCmd cmd);
}

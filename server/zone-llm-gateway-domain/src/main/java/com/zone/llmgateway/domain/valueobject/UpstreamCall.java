package com.zone.llmgateway.domain.valueobject;

import com.alibaba.fastjson2.JSONObject;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一次上游调用请求（由 core 解析路由后构造；适配层不接触数据库）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpstreamCall {

    /**
     * 上游 provider：zhipu/deepseek/siliconflow/openai_compat/mock
     */
    private String provider;
    private Long channelId;
    private String channelCode;

    /**
     * 上游真实模型名
     */
    private String model;

    /**
     * base_url（mock 渠道为空）
     */
    private String baseUrl;

    /**
     * 已解引用的凭据（ENV_REF 环境变量 / ENCRYPTED 解密结果；mock 为 null）
     */
    private String apiKey;

    /**
     * 归一化前的完整请求体（model 已替换为上游模型名，其余字段原样）
     */
    private JSONObject body;

    private int connectTimeoutMs;
    private int responseTimeoutMs;
    /**
     * 流式相邻两帧（含首帧）最大间隔
     */
    private int streamIdleTimeoutMs;

    /**
     * mock 渠道配置（gw_channel.extra：chunkIntervalMs/totalTokens/failRate/failCode）
     */
    private JSONObject mockConfig;
}

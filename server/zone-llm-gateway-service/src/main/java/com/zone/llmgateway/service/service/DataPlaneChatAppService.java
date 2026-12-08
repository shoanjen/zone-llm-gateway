package com.zone.llmgateway.service.service;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.service.request.DataPlaneChatCmd;

/**
 * 数据面 chat 用例契约（FR-01/09）：认证后编排（摘要加工/治理/订阅接线/断连轮询/
 * 错误事件组装/并发释放）的唯一归属地；接入层仅做传输适配与写出。
 * 接口与实现分离：接口在本包、实现在 .impl 子包（对齐模板手册 §5.3）。
 */
public interface DataPlaneChatAppService {

    /** 非流式执行结果（协议域 JSONObject 负载豁免）。 */
    record NonStreamChatResult(JSONObject body, String channelCode, int retried, String traceId) {
    }

    /**
     * 非流式对话：认证+摘要+治理+容灾+计量全链，finally 释放并发额度。
     *
     * @param cmd  chat 命令（Bearer 凭据/客户端 IP）
     * @param body OpenAI 兼容请求体
     * @return 响应体与归因元数据（渠道/重试跳数/traceId）
     * @throws com.zone.llmgateway.domain.GatewayException 治理拒绝或容灾穷尽（429/403/404/502 等定码）
     */
    NonStreamChatResult chatOnce(DataPlaneChatCmd cmd, JSONObject body);

    /**
     * 流式对话：订阅接线与断连轮询在应用层；帧/错误事件经 sink 回调交付（首帧前失败同样走 error 事件）。
     *
     * @param cmd  chat 命令（Bearer 凭据/客户端 IP）
     * @param body OpenAI 兼容请求体
     * @param sink 流式交付 SPI（接入层 PrintWriter 原语实现）
     */
    void chatStreaming(DataPlaneChatCmd cmd, JSONObject body, DataPlaneStreamSink sink);
}

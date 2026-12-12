package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.PlaygroundChatReq;
import com.zone.llmgateway.service.response.PlayChatRes;

/**
 * PlaygroundAppService 用例契约（接口与实现分离：接口在本包、实现在 .impl 子包，对齐模板手册 §5.3）。
 * 编排（上下文构造/治理/订阅接线/meta 回填/并发释放）全部归应用层；SSE 桥接经
 * {@link PlaygroundStreamSink} SPI 由 web 层交付（项目 IO 基线 MVC + SseEmitter）。
 */
public interface PlaygroundAppService {

    /**
     * 非流式对话：治理+容灾+计量全链路，返回 OpenAI 兼容体与运行 meta（并发槽 finally 释放）。
     *
     * @param req 对话请求（model/messages/采样参数）
     * @return OpenAI 兼容体 + meta（渠道/TTFT/tokens/retried）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 虚拟应用缺失（INTERNAL_ERROR/SYS-9999）
     * @throws com.zone.llmgateway.domain.GatewayException 治理拒绝或容灾穷尽（定码透传）
     */
    PlayChatRes chatOnce(PlaygroundChatReq req);

    /**
     * 流式对话：帧/命名事件/完成经 sink 回调交付；开流后的异常以 error 事件 + complete 收尾。
     * 并发额度在上游完成、出错、客户端断开（订阅取消）三种结束时各归还一次，合计恰好一次。
     *
     * @param req  对话请求（stream=true）
     * @param sink 流式交付 SPI（web 层 SseEmitter 实现）
     * @throws com.zone.llmgateway.domain.GatewayException 开流前失败（治理拒绝等）：定码透传，由全局 advice 转为 ZoneResult 错误
     */
    void chatStreaming(PlaygroundChatReq req, PlaygroundStreamSink sink);
}

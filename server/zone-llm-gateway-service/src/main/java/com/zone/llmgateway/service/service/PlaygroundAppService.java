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
     * 非流式对话：治理+容灾+计量全链路，返回 OpenAI 兼容体与运行 meta。
     */
    PlayChatRes chatOnce(PlaygroundChatReq req);

    /**
     * 流式对话：帧/命名事件/完成经 sink 回调交付；异常以 error 事件 + complete 收尾。
     */
    void chatStreaming(PlaygroundChatReq req, PlaygroundStreamSink sink);
}

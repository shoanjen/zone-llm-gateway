package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.PlaygroundChatReq;
import com.zone.llmgateway.service.service.PlaygroundAppService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Playground 调试台接入（FR-21 / spec admin-api R8）：非流式 JSON / 流式 SSE 双协议端点，
 * 返回 Object 为本端点声明的协议豁免；编排全部在 PlaygroundAppService（事件时序经
 * PlaygroundStreamSink SPI 回调），web 层仅持有 SseEmitter 原语（项目 IO 基线 MVC）。
 */
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequiredArgsConstructor
public class PlaygroundController {

    /**
     * 流式 SSE 超时 5 分钟（覆盖慢模型）。
     */
    private static final long SSE_TIMEOUT_MILLIS = 300_000L;

    private final PlaygroundAppService playgroundAppService;

    @PostMapping(value = "/playground/chat", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Object chat(@Valid @RequestBody PlaygroundChatReq req) {
        if (Boolean.FALSE.equals(req.getStream())) {
            return ZoneResult.ok(playgroundAppService.chatOnce(req));
        }
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MILLIS);
        playgroundAppService.chatStreaming(req, new PlaygroundSseSink(emitter));
        return emitter;
    }
}

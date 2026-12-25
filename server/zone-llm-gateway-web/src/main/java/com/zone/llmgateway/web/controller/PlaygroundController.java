package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.PlaygroundChatReq;
import com.zone.llmgateway.service.service.PlaygroundAppService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Playground", description = "对话调试台：以虚拟应用身份走完整数据面管道（治理/容灾/计量），双协议端点（FR-21 / spec admin-api R8）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.MEMBER})
@RequiredArgsConstructor
public class PlaygroundController {

    /**
     * 流式 SSE 超时 5 分钟（覆盖慢模型）。
     */
    private static final long SSE_TIMEOUT_MILLIS = 300_000L;

    private final PlaygroundAppService playgroundAppService;

    /**
     * 对话调试（双协议豁免）：stream=false 返回一次性 JSON；stream=true 返回 SSE 流
     * （event=delta/meta/error，meta 回填渠道/TTFT/tokens/retried）。
     */
    @Operation(summary = "对话调试（双协议）：stream=false 一次性 JSON，true 返回 SSE 流")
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

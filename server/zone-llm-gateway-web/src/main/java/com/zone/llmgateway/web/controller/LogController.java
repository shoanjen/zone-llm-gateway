package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.LogPageReq;
import com.zone.llmgateway.service.response.LogDetailRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.RequestLogRes;
import com.zone.llmgateway.service.service.LogQueryAppService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 调用日志检索与详情接入（FR-26 / spec admin-api R5；分页 POST 化，详情保留 GET 白名单）。
 */
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequiredArgsConstructor
public class LogController {

    private final LogQueryAppService logQueryAppService;

    @PostMapping("/logs/page")
    public ZoneResult<PageRes<RequestLogRes>> page(@Valid @RequestBody LogPageReq req) {
        var result = logQueryAppService.page(req);
        return ZoneResult.ok(result);
    }

    /**
     * GET 白名单：路径参数详情。
     */
    @GetMapping("/logs/{traceId}")
    public ZoneResult<LogDetailRes> detail(@PathVariable String traceId) {
        return ZoneResult.ok(logQueryAppService.detail(traceId));
    }
}

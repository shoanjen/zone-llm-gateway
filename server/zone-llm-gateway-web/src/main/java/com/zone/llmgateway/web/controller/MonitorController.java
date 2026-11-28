package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.response.MonitorSnapshotRes;
import com.zone.llmgateway.service.service.MonitorAppService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 实时监控快照接入（FR-22 / spec admin-api R7；动作式 POST）。
 */
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequiredArgsConstructor
public class MonitorController {

    private final MonitorAppService monitorAppService;

    @PostMapping("/monitor/snapshot")
    public ZoneResult<MonitorSnapshotRes> snapshot() {
        return ZoneResult.ok(monitorAppService.snapshot());
    }
}

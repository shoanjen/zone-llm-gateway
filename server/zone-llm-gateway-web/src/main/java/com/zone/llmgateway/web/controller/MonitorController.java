package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.response.MonitorSnapshotRes;
import com.zone.llmgateway.service.service.MonitorAppService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 实时监控快照接入（FR-22 / spec admin-api R7；动作式 POST）。
 */
@Tag(name = "实时监控", description = "进程内实时窗口快照：QPM/5 分钟请求量/错误率/渠道健康（FR-22 / spec admin-api R7）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.READ_ONLY})
@RequiredArgsConstructor
public class MonitorController {

    private final MonitorAppService monitorAppService;

    /** 监控快照：读进程内环形窗口（60s QPM/5min 请求量与错误率）与渠道健康滑动窗。 */
    @Operation(summary = "监控快照：实时窗口指标与渠道健康（Dashboard 5s 轮询）")
    @PostMapping("/monitor/snapshot")
    public ZoneResult<MonitorSnapshotRes> snapshot() {
        return ZoneResult.ok(monitorAppService.snapshot());
    }
}

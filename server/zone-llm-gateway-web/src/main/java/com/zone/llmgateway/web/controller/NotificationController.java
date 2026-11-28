package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.AuditPageReq;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.NotifListReq;
import com.zone.llmgateway.service.response.AuditLogRes;
import com.zone.llmgateway.service.response.MarkedRes;
import com.zone.llmgateway.service.response.NotificationListRes;
import com.zone.llmgateway.service.response.NotificationRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.NotificationAdminService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 告警通知与审计日志接入（FR-23 / FR-12；动作式 POST）。
 */
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationAdminService notificationAdminService;

    @PostMapping("/notifications/page")
    public ZoneResult<NotificationListRes> list(@Valid @RequestBody NotifListReq req) {
        return ZoneResult.ok(notificationAdminService.list(req));
    }

    @PostMapping("/notifications/read")
    public ZoneResult<NotificationRes> markRead(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(notificationAdminService.markRead(req));
    }

    @PostMapping("/notifications/read-all")
    public ZoneResult<MarkedRes> markAllRead() {
        return ZoneResult.ok(notificationAdminService.markAllRead());
    }

    @PostMapping("/audit/page")
    public ZoneResult<PageRes<AuditLogRes>> audit(@Valid @RequestBody AuditPageReq req) {
        var result = notificationAdminService.auditPage(req);
        return ZoneResult.ok(result);
    }
}

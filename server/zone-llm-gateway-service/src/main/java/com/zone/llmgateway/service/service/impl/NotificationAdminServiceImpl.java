package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.entity.AuditLog;
import com.zone.llmgateway.domain.entity.Notification;
import com.zone.llmgateway.domain.repository.AuditLogRepository;
import com.zone.middleware.common.error.BusinessError;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import com.zone.llmgateway.domain.repository.NotificationRepository;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.service.converter.LogConverter;
import com.zone.llmgateway.service.converter.NotificationConverter;
import com.zone.llmgateway.service.request.AuditPageReq;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.NotifListReq;
import com.zone.llmgateway.service.response.AuditLogRes;
import com.zone.llmgateway.service.response.NotificationListRes;
import com.zone.llmgateway.service.response.MarkedRes;
import com.zone.llmgateway.service.response.NotificationRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.NotificationAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 告警通知与审计日志（FR-23 / FR-12）。
 */
@Service
@RequiredArgsConstructor
public class NotificationAdminServiceImpl implements NotificationAdminService {

    private final NotificationRepository notificationRepository;
    private final AuditLogRepository auditLogRepository;
    private final NotificationConverter notificationConverter;
    private final LogConverter logConverter;

    public NotificationListRes list(NotifListReq req) {
        return guard("list", () -> doList(req));
    }

    private NotificationListRes doList(NotifListReq req) {
        List<NotificationRes> records = notificationRepository.list(req.isOnlyUnread(), req.getLimit())
                .stream().map(notificationConverter::toRes).toList();
        return new NotificationListRes(records, notificationRepository.unreadCount());
    }

    public NotificationRes markRead(IdReq req) {
        return guard("markRead", () -> doMarkRead(req));
    }

    private NotificationRes doMarkRead(IdReq req) {
        notificationRepository.markRead(req.getId());
        Notification fresh = notificationRepository.findById(req.getId())
                .orElseThrow(() -> new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "通知不存在"));
        return notificationConverter.toRes(fresh);
    }

    public MarkedRes markAllRead() {
        return guard("markAllRead", () -> doMarkAllRead());
    }

    private MarkedRes doMarkAllRead() {
        return new MarkedRes(notificationRepository.markAllRead());
    }

    public PageRes<AuditLogRes> auditPage(AuditPageReq req) {
        return guard("auditPage", () -> doAuditPage(req));
    }

    private PageRes<AuditLogRes> doAuditPage(AuditPageReq req) {
        PageResult<AuditLog> result = auditLogRepository.page(req.getPage(), req.getSize());
        return new PageRes<>(result.records().stream().map(logConverter::toAuditRes).toList(), result.total());
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }

    private void guardRun(String method, Runnable action) {
        guard(method, () -> {
            action.run();
            return null;
        });
    }
}

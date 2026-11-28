package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.AuditPageReq;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.NotifListReq;
import com.zone.llmgateway.service.response.AuditLogRes;
import com.zone.llmgateway.service.response.MarkedRes;
import com.zone.llmgateway.service.response.NotificationListRes;
import com.zone.llmgateway.service.response.NotificationRes;
import com.zone.llmgateway.service.response.PageRes;

/**
 * NotificationAdminService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface NotificationAdminService {

    NotificationListRes list(NotifListReq req);

    NotificationRes markRead(IdReq req);

    MarkedRes markAllRead();

    PageRes<AuditLogRes> auditPage(AuditPageReq req);
}

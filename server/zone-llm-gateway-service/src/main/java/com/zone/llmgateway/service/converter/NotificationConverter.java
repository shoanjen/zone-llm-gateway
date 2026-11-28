package com.zone.llmgateway.service.converter;

import com.zone.llmgateway.domain.entity.Notification;
import com.zone.llmgateway.service.response.NotificationRes;
import org.springframework.stereotype.Component;

/**
 * Notification 实体 → 通知 Res（unread 为实体派生只读属性）。
 */
@Component
public class NotificationConverter {

    public NotificationRes toRes(Notification n) {
        return new NotificationRes(n.getId(), n.getLevel(), n.getType(), n.getTitle(), n.getContent(),
                n.getResourceType(), n.getResourceId(), n.getReadStatus(), n.isUnread(), n.getCreatedAt(), n.getReadAt());
    }
}

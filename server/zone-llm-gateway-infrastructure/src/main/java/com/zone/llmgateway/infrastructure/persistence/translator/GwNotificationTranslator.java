package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.Notification;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwNotificationDO;

/**
 * DO ↔ 领域实体转换器：GwNotificationDO ↔ Notification（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwNotificationTranslator {

    private GwNotificationTranslator() {
    }

    public static Notification toEntity(GwNotificationDO d) {
        if (d == null) return null;
        Notification e = new Notification();
        e.setId(d.getId());
        e.setLevel(d.getLevel());
        e.setType(d.getType());
        e.setTitle(d.getTitle());
        e.setContent(d.getContent());
        e.setResourceType(d.getResourceType());
        e.setResourceId(d.getResourceId());
        e.setReadStatus(d.getReadStatus());
        e.setCreatedAt(d.getCreatedAt());
        e.setReadAt(d.getReadAt());
        return e;
    }

    public static GwNotificationDO toDo(Notification e) {
        if (e == null) return null;
        GwNotificationDO d = new GwNotificationDO();
        d.setId(e.getId());
        d.setLevel(e.getLevel());
        d.setType(e.getType());
        d.setTitle(e.getTitle());
        d.setContent(e.getContent());
        d.setResourceType(e.getResourceType());
        d.setResourceId(e.getResourceId());
        d.setReadStatus(e.getReadStatus());
        d.setCreatedAt(e.getCreatedAt());
        d.setReadAt(e.getReadAt());
        return d;
    }
}

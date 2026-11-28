package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.Notification;

import java.util.List;

/**
 * 站内通知仓储（FR-23 / spec usage-governance R9）：落库与查询（gw_notification）。
 */
public interface NotificationRepository {

    /**
     * 落库一条站内通知（readStatus=未读/createdAt 由实现侧补齐；入参对象化=实体直载）。
     */
    void record(Notification n);

    java.util.Optional<Notification> findById(Long id);

    List<Notification> list(boolean onlyUnread, int limit);

    long unreadCount();

    void markRead(Long id);

    int markAllRead();
}

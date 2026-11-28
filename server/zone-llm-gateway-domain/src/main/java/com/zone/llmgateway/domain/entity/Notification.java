package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 告警通知（design D3，第 12 张表）。
 */
@Data
public class Notification {

    private Long id;

    /**
     * info/warning/critical
     */
    private String level;
    /**
     * channel_fail/balance_exhausted/quota_usage/high_error_rate
     */
    private String type;
    private String title;
    private String content;
    private String resourceType;
    private String resourceId;
    /**
     * 0未读 1已读
     */
    private Integer readStatus;
    private LocalDateTime createdAt;
    private LocalDateTime readAt;

    // ===== 业务规则（自 NotificationService 提炼） =====

    public boolean isUnread() {
        return readStatus == null || readStatus == 0;
    }

    /**
     * 标记已读（幂等：已读再标记为无操作）。
     */
    public void markRead() {
        if (isUnread()) {
            this.readStatus = 1;
            this.readAt = java.time.LocalDateTime.now();
        }
    }
}

package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 告警通知（design D3，第 12 张表）。
 */
@Data
@TableName("gw_notification")
public class GwNotificationDO {

    @TableId(type = IdType.AUTO)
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
}

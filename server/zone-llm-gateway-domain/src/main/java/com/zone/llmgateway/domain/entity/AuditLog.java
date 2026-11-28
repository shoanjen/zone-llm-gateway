package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理操作审计（保留 1 年）。
 */
@Data
public class AuditLog {

    private Long id;

    private Long adminUserId;
    private String username;
    private String action;
    private String resourceType;
    private String resourceId;
    private String beforeJson;
    private String afterJson;
    private String ip;
    private LocalDateTime createdAt;
}

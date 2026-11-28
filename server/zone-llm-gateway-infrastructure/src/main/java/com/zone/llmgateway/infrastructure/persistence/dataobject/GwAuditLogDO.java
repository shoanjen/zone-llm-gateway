package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理操作审计（保留 1 年）。
 */
@Data
@TableName("gw_audit_log")
public class GwAuditLogDO {

    @TableId(type = IdType.AUTO)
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

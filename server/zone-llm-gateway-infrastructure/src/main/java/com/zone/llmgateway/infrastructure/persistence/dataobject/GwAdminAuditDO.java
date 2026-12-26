package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理操作审计台账（批 4；表 gw_admin_audit，只增——无应用层 UPDATE/DELETE 单条路径）。
 */
@Data
@TableName("gw_admin_audit")
public class GwAdminAuditDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private LocalDateTime createdAt;
    private Long actorMemberId;
    private String actorName;
    /** MEMBER / SYSTEM */
    private String actorKind;
    private String action;
    private String resourceType;
    private String resourceId;
    /** 掩码+截断后的载荷 JSON */
    private String summary;
    /** OK / FAIL */
    private String result;
    private String code;
    private String clientIp;
    private String traceId;
    private String reqId;
}

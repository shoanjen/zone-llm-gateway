package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审计台账行（批 4，data-model §1/§3）：gw_admin_audit 只增表的应用侧投影。
 * created_at 由库时间生成；应用侧无 UPDATE/DELETE 路径（唯保留期 Job 批删）。
 */
@Data
public class AuditRecord {

    private Long id;
    private LocalDateTime createdAt;
    /** 真实操作成员；SYSTEM 行为 null */
    private Long actorMemberId;
    /** 成员名/账号；系统记作业名（如 system:startup-seed） */
    private String actorName;
    /** MEMBER / SYSTEM */
    private String actorKind;
    private String action;
    private String resourceType;
    /** 字符串复合定位（如 app:2）；可空 */
    private String resourceId;
    /** 掩码+截断后的载荷 JSON */
    private String summary;
    /** OK / FAIL */
    private String result;
    /** 失败码；成功为 null */
    private String code;
    private String clientIp;
    private String traceId;
    private String reqId;
}

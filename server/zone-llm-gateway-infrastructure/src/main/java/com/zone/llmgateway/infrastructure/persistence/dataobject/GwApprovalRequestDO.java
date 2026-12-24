package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 准入/提额申请单（批 3b；表 gw_approval_request，uk_pending 部分唯一）。
 */
@Data
@TableName("gw_approval_request")
public class GwApprovalRequestDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String type;
    private Long appId;
    private Long teamId;
    private Long applicantMemberId;
    private String status;
    /** 载荷 JSON 字符串（接入=签发参数；提额=field/currentValue/desiredValue/reason） */
    private String payload;
    private String field;
    /** 在途=1，终态=NULL */
    private Integer pendingFlag;
    private Long approverMemberId;
    private LocalDateTime decidedAt;
    private String rejectReason;
    private LocalDateTime claimExpireAt;
    private Integer claimed;
    private LocalDateTime createdAt;
}

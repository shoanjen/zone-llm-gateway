package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 应用（限流/配额归属单位）。
 */
@Data
@TableName("gw_app")
public class GwAppDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String appCode;
    private String name;
    /**
     * 1启用 0禁用
     */
    private Integer status;
    private Integer qpmLimit;
    private Integer concurrencyLimit;
    private Long dailyTokenQuota;
    private Long monthlyTokenQuota;
    /**
     * 应用默认路由链（NULL=未设置，走全局 alias 匹配）
     */
    private Long defaultRouteId;
    private String remark;
    private Long teamId;
    /** 批 3b 审批门槛（默认 0） */
    private Integer approvalKeyIssue;
    private Integer approvalQuotaIncrease;
    /** 批 3a 预算列 */
    private java.math.BigDecimal budgetLimit;
    private Integer budgetAlertPct;
    private Integer budgetHardStop;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

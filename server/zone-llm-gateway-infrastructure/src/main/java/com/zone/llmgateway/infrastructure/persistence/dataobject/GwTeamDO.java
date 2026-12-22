package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 团队。
 */
@Data
@TableName("gw_team")
public class GwTeamDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String code;
    private String name;
    private Integer status;
    private String source;
    private String externalId;
    /** 批 3a 预算列 */
    private java.math.BigDecimal budgetLimit;
    private Integer budgetAlertPct;
    private Integer budgetHardStop;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

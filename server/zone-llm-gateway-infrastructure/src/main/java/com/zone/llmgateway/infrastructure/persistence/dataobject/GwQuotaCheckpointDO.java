package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 配额 checkpoint（Redis 为实时真源）。
 */
@Data
@TableName("gw_quota_checkpoint")
public class GwQuotaCheckpointDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long appId;
    /**
     * 1=日 2=月
     */
    private Integer periodType;
    /**
     * 2026-11-13 / 2026-11
     */
    private String period;
    private Long tokensUsed;
    private LocalDateTime updatedAt;
}

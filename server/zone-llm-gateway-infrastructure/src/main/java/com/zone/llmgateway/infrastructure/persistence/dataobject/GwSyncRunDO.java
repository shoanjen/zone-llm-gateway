package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 通讯录同步历史。
 */
@Data
@TableName("gw_sync_run")
public class GwSyncRunDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String sourceType;
    private String triggerType;
    private String status;
    private Integer deptAdded;
    private Integer deptDisabled;
    private Integer memberAdded;
    private Integer memberUpdated;
    private Integer memberDisabled;
    private Integer keysDisabled;
    private String message;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}

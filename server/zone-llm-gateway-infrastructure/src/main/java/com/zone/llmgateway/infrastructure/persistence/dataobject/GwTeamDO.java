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
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

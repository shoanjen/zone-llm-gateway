package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 成员-团队关系。
 */
@Data
@TableName("gw_team_member")
public class GwTeamMemberDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long teamId;
    private Long memberId;
    private String teamRole;
    private LocalDateTime createdAt;
}

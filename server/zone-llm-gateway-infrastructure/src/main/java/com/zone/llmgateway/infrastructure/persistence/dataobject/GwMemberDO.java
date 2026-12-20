package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 成员。
 */
@Data
@TableName("gw_member")
public class GwMemberDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;
    private String name;
    private String phone;
    private String email;
    private String passwordHash;
    private String globalRole;
    private Integer status;
    private String source;
    private LocalDateTime lastLoginAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

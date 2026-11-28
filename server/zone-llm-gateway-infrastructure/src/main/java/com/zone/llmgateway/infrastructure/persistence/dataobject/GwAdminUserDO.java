package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理员。
 */
@Data
@TableName("gw_admin_user")
public class GwAdminUserDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;
    private String passwordHash;
    private Integer status;
    private LocalDateTime lastLoginAt;
}

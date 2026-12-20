package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 登录身份。
 */
@Data
@TableName("gw_login_identity")
public class GwLoginIdentityDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long memberId;
    private String source;
    private String externalId;
    private String externalUnionId;
    private String displayName;
    private LocalDateTime createdAt;
}

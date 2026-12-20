package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 身份源配置（凭据列存 AES-GCM 密文）。
 */
@Data
@TableName("gw_identity_source")
public class GwIdentitySourceDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String type;
    private Integer enabled;
    private String credentialCipher;
    private Integer syncIntervalMinutes;
    private LocalDateTime lastSyncAt;
    private LocalDateTime updatedAt;
}

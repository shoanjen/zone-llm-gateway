package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 上游渠道。
 */
@Data
@TableName("gw_channel")
public class GwChannelDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String code;
    private String name;
    /**
     * zhipu/deepseek/siliconflow/openai_compat/mock
     */
    private String provider;
    private String baseUrl;
    private Integer timeoutMs;
    /**
     * ENV_REF/ENCRYPTED/NONE
     */
    private String credentialMode;
    private String credentialRef;
    private String credentialCipher;
    /**
     * 1启用 0禁用 2待配置
     */
    private Integer status;
    /**
     * JSON：mock 配置等
     */
    private String extra;
    /**
     * 仅入参：ENCRYPTED 模式录入的明文凭据（后端 AES-GCM 加密后入 credentialCipher，永不回读/落日志）
     */
    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    private transient String credentialPlain;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

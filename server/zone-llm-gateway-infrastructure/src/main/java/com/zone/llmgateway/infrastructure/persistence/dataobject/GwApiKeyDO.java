package com.zone.llmgateway.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * API 密钥（只存哈希；keyPrefix 为展示串：前 12 位…后 4 位）。
 */
@Data
@TableName("gw_api_key")
public class GwApiKeyDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long appId;
    /**
     * 密钥级路由覆盖（NULL=跟随应用默认）
     */
    private Long routeId;
    private String name;
    /**
     * 归属人（人名/工号/邮箱前缀，签发时落定，签发后不修改）
     */
    private String owner;
    private String keyPrefix;
    private String salt;
    private String keyHash;
    /**
     * 1启用 0禁用
     */
    private Integer status;
    private LocalDateTime expireAt;
    /** 批 3a 公平使用限额（NULL/0=不设限） */
    private Integer qpmLimit;
    private Integer concurrencyLimit;
    private Long dailyTokenQuota;
    private LocalDateTime lastUsedAt;
    private LocalDateTime createdAt;
    private String createdBy;
    private Long ownerMemberId;
    private Long issuedByMemberId;
}

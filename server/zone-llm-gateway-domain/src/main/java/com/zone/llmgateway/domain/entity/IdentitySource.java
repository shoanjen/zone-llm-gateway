package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 身份源配置（type 唯一；凭据为 AES-GCM 密文，加解密归仓储实现，不落实体明文）。
 * LOCAL 恒可用，不落本表。
 */
@Data
public class IdentitySource {

    private Long id;

    /** FEISHU/WECOM/DINGTALK */
    private String type;
    /** 1启用 0停用 */
    private Integer enabled;
    /** base64(iv||aes-gcm(json))，JSON 含 appKey/appSecret/corpId/agentId/redirectUri */
    private String credentialCipher;
    /** 0=不自动同步；>0 固定周期（分钟） */
    private Integer syncIntervalMinutes;
    private LocalDateTime lastSyncAt;
    private LocalDateTime updatedAt;

    // ===== 业务规则 =====

    public boolean isEnabled() {
        return enabled != null && enabled == 1;
    }
}

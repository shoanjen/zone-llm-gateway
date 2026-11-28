package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 上游渠道。
 */
@Data
public class Channel {

    public static final int STATUS_ENABLED = 1;
    public static final int STATUS_DISABLED = 0;
    public static final int STATUS_PENDING = 2;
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

    // ===== 业务规则（自 ChannelController/CredentialResolver 提炼） =====
    /**
     * JSON：mock 配置等
     */
    private String extra;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /**
     * 生效状态：1=可用（含 mock 注入等），0=禁用，2=待配置（无有效凭据）。
     */
    public boolean isEnabled() {
        return status != null && status == STATUS_ENABLED;
    }

    public boolean isPendingConfig() {
        return status != null && status == STATUS_PENDING;
    }

    public void disable() {
        this.status = STATUS_DISABLED;
    }

    public void enable() {
        this.status = STATUS_ENABLED;
    }

    /**
     * 凭据模式合法性：ENV_REF 必须有环境变量引用；CIPHER 必须有密文。
     */
    public void assertCredentialConsistent() {
        if ("ENV_REF".equals(credentialMode)) {
            if (credentialRef == null || credentialRef.isBlank()) {
                throw new IllegalStateException("ENV_REF 模式必须提供凭据环境变量引用");
            }
        }
        if ("CIPHER".equals(credentialMode) && (credentialCipher == null || credentialCipher.isBlank())) {
            throw new IllegalStateException("CIPHER 模式必须提供加密凭据");
        }
    }

    /**
     * 渠道级超时（null=治理默认值）。
     */
    public int effectiveTimeoutMs(int fallback) {
        return timeoutMs == null || timeoutMs <= 0 ? fallback : timeoutMs;
    }
}

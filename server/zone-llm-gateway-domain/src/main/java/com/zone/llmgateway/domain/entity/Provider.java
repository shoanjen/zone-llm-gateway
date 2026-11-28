package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 上游厂商（渠道表单下拉数据源；adapter 决定流量分发的适配器类型）。
 */
@Data
public class Provider {

    private Long id;

    /**
     * 厂商编码（渠道 provider 引用）
     */
    private String code;
    /**
     * 显示名（下拉展示中文）
     */
    private String displayName;
    /**
     * 适配器类型：zhipu/deepseek/siliconflow/openai_compat/mock
     */
    private String adapter;
    /**
     * 默认 base_url 占位（mock 为空）
     */
    private String baseUrl;
    /**
     * 默认凭据环境变量名占位（mock 为空）
     */
    private String envKey;
    /**
     * 1启用 0禁用（停用后渠道表单下拉不展示）
     */
    private Integer status;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // ===== 业务规则（自 ProviderController 提炼） =====

    public boolean isEnabled() {
        return status != null && status == 1;
    }

    public void disable() {
        this.status = 0;
    }

    public void enable() {
        this.status = 1;
    }

    /**
     * adapter 白名单校验：注册表键集合由调用方传入（领域层不认识基础设施注册表）。
     */
    public void assertAdapterSupported(java.util.Set<String> supportedAdapters) {
        if (adapter == null || !supportedAdapters.contains(adapter)) {
            throw new IllegalStateException("不支持的 adapter: " + adapter);
        }
    }
}

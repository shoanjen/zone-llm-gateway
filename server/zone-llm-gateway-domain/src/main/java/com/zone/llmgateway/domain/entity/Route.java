package com.zone.llmgateway.domain.entity;

import lombok.Data;

/**
 * 路由别名（对外模型名）。
 */
@Data
public class Route {

    private Long id;

    private String alias;
    /**
     * 路由名称：人类可读显示名，可修改；不参与调用语义（调用仍按 alias 解析）
     */
    private String name;
    private Integer maxFailover;
    private Integer status;
    private String remark;

    // ===== 业务规则（自 RouteController/add-route-name 提炼） =====

    /**
     * 路由名称归一：创建未传兜底 alias；alias 唯一且不可改（调用语义身份）。
     */
    public static String normalizeName(String name, String alias) {
        return name == null || name.isBlank() ? alias : name.trim();
    }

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
     * 名称 ≤64 字符（add-route-name spec）。
     */
    public void applyName(String name) {
        if (name != null && name.length() > 64) {
            throw new IllegalStateException("路由名称超过 64 字符");
        }
        this.name = name;
    }

    /**
     * 单请求最大尝试候选数（null=治理默认值）。
     */
    public int effectiveMaxFailover(int fallback) {
        return maxFailover == null || maxFailover <= 0 ? fallback : maxFailover;
    }
}

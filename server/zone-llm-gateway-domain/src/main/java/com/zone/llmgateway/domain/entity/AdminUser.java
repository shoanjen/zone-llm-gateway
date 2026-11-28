package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理员。
 */
@Data
public class AdminUser {

    private Long id;

    private String username;
    private String passwordHash;
    private Integer status;
    private LocalDateTime lastLoginAt;

    // ===== 业务规则（自 AuthController 提炼） =====

    public boolean isActive() {
        return status != null && status == 1;
    }

    public void disable() {
        this.status = 0;
    }

    public void enable() {
        this.status = 1;
    }

    public void recordLogin(java.time.LocalDateTime at) {
        this.lastLoginAt = at;
    }
}

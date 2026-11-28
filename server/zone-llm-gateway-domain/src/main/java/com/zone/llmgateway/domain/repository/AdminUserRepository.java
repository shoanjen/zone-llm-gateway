package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.AdminUser;

/**
 * 管理员账号仓储。
 */
public interface AdminUserRepository {

    AdminUser findByUsername(String username);

    void recordLogin(Long id, java.time.LocalDateTime at);
}

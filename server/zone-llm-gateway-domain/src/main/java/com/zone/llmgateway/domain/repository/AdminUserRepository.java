package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.AdminUser;

/**
 * 管理员账号仓储。
 */
public interface AdminUserRepository {

    /**
     * 按用户名查管理员；不存在返回 null。
     *
     * @param username 登录名
     * @return 管理员实体或 null
     */
    AdminUser findByUsername(String username);

    /**
     * 更新最近登录时间。
     *
     * @param id 管理员 id
     * @param at 登录时间
     */
    void recordLogin(Long id, java.time.LocalDateTime at);
}

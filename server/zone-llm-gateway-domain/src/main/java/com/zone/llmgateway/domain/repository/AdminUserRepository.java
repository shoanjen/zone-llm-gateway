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
     * 管理员总数（首管理员初始化的空表判定）。
     *
     * @return 管理员数量
     */
    long count();

    /**
     * 新增管理员并回写自增 id。
     *
     * @param admin 管理员实体（用户名/密码哈希/状态）
     */
    void save(AdminUser admin);

    /**
     * 更新最近登录时间。
     *
     * @param id 管理员 id
     * @param at 登录时间
     */
    void recordLogin(Long id, java.time.LocalDateTime at);
}

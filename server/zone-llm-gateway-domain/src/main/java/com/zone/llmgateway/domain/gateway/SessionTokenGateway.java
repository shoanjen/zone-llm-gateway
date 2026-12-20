package com.zone.llmgateway.domain.gateway;

/**
 * 管理面会话令牌防腐网关：签发与吊销的领域侧抽象（suite ZoneTokenService 的 Redis 可吊销会话）。
 * 解析侧归 web 层拦截器（zone-middleware-security 落位 web，ZoneTokenService 直用合规）。
 */
public interface SessionTokenGateway {

    /**
     * 签发成员会话令牌（载荷 = userId + username + globalRole；多端互斥/TTL 由套件配置决定）。
     *
     * @param userId     成员 id
     * @param username   登录名
     * @param globalRole 全局角色常量（签发时快照入载荷；存量会话无此键）
     * @return 签发的会话令牌
     */
    String issue(String userId, String username, String globalRole);

    /**
     * 吊销当前令牌（登出即时失效）。
     *
     * @param token 待吊销令牌
     */
    void revoke(String token);

    /**
     * 吊销某成员全部在线会话（停用/改密强制下线）。
     *
     * @param userId 成员 id
     */
    void revokeAllForUser(String userId);
}

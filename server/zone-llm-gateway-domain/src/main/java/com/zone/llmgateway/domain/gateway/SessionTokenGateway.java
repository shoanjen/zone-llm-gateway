package com.zone.llmgateway.domain.gateway;

/**
 * 管理面会话令牌防腐网关：签发与吊销的领域侧抽象（suite ZoneTokenService 的 Redis 可吊销会话）。
 * 解析侧归 web 层拦截器（zone-middleware-security 落位 web，ZoneTokenService 直用合规）。
 */
public interface SessionTokenGateway {

    /**
     * 签发管理员会话令牌（载荷 = userId + username；多端互斥/TTL 由套件配置决定）。
     */
    String issue(String userId, String username);

    /**
     * 吊销当前令牌（登出即时失效）。
     */
    void revoke(String token);

    /**
     * 吊销某管理员全部在线会话（禁用/改密强制下线）。
     */
    void revokeAllForUser(String userId);
}

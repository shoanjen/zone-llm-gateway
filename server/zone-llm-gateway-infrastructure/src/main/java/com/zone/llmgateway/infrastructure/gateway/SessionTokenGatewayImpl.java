package com.zone.llmgateway.infrastructure.gateway;

import com.zone.llmgateway.domain.gateway.SessionTokenGateway;
import com.zone.middleware.security.token.ZoneTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 会话令牌网关实现：suite ZoneTokenService 门面收口（Redis 会话，可吊销）。
 * 载荷字段名 userId/username 与 domain 值对象 AdminSession 保持一致——
 * ZoneSecurityContext.currentUser(AdminSession.class) 依赖 rawJson 字段名回读。
 */
@Component
@RequiredArgsConstructor
public class SessionTokenGatewayImpl implements SessionTokenGateway {

    private final ZoneTokenService tokenService;

    @Override
    public String issue(String userId, String username) {
        return tokenService.issueToken(userId, new AdminTokenPayload(userId, username));
    }

    @Override
    public void revoke(String token) {
        tokenService.revokeToken(token);
    }

    @Override
    public void revokeAllForUser(String userId) {
        tokenService.revokeUserTokens(userId);
    }

    /**
     * 令牌载荷（JSON 字段名 = AdminSession 值对象字段名，suite 约定 userId 键）。
     */
    record AdminTokenPayload(String userId, String username) {
    }
}

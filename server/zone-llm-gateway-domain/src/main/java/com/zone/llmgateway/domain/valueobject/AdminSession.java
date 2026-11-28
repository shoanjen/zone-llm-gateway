package com.zone.llmgateway.domain.valueobject;

/**
 * 管理员会话主体（不可变值对象）：suite 会话令牌载荷的领域侧形态。
 * 字段名 userId/username 为 suite 约定（ZoneUserContext 从 rawJson 按 userId 键提取），不可改名。
 */
public record AdminSession(String userId, String username) {
}

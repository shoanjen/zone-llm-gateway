package com.zone.llmgateway.domain.valueobject;

/**
 * 管理员会话主体（不可变值对象）：suite 会话令牌载荷的领域侧形态。
 * 字段名 userId/username 为 suite 约定（ZoneUserContext 从 rawJson 按 userId 键提取），不可改名。
 * globalRole 为批 2 新增键：签发时写入；存量会话（无该键）解析为 null，web 层兜底查库。
 */
public record AdminSession(String userId, String username, String globalRole) {
}

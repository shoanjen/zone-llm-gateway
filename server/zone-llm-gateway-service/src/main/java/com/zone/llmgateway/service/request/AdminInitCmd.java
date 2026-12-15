package com.zone.llmgateway.service.request;

/**
 * 首管理员初始化命令（启动流程装配后传入）：环境变量优先、yml 回退后的最终值。
 *
 * @param username 管理员用户名
 * @param password 初始密码明文（仅启动内存内流转，不落日志/库）
 */
public record AdminInitCmd(String username, String password) {
}

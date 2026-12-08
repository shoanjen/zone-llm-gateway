package com.zone.llmgateway.service.request;

/**
 * 数据面鉴权命令（入参对象化：Bearer 密钥 / 客户端 IP / 模型别名，规范「方法入参 >= 2 抽对象」）。
 *
 * @param bearerToken Authorization 头原文（含或不含 Bearer 前缀均可）
 * @param clientIp    客户端 IP（X-Forwarded-For 首段或 remoteAddr）
 * @param alias       请求目标模型别名（/models 探测场景可为 null）
 * @param path        请求 URI（如 /v1/chat/completions），落平台 access 行 path 列
 */
public record DataPlaneAuthCmd(String bearerToken, String clientIp, String alias, String path) {
}

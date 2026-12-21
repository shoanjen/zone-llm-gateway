package com.zone.llmgateway.service.request;

/**
 * OAuth 登录命令（外部 code 换身份 + 合并识别；入参对象化）。
 *
 * @param source      身份源类型（FEISHU/WECOM/DINGTALK）
 * @param code        OAuth 授权码（前端中转）
 * @param redirectUri 回跳地址（可空，缺省取身份源配置）
 * @param clientIp    客户端 IP（复用登录锁）
 */
public record OAuthLoginCmd(String source, String code, String redirectUri, String clientIp) {
}

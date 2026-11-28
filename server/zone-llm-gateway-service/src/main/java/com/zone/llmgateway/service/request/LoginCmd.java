package com.zone.llmgateway.service.request;

/**
 * 登录命令（入参对象化：账号/口令/客户端 IP）。
 */
public record LoginCmd(String username, String password, String clientIp) {
}

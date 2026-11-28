package com.zone.llmgateway.service.response;

/**
 * 当前管理员会话信息（GET /auth/me 白名单出参）。
 */
public record AdminMeRes(long uid, String username) {
}

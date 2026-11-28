package com.zone.llmgateway.service.response;

/** 登出确认出参（会话吊销时间，ISO-8601）。 */
public record LogoutRes(String revokedAt) {
}

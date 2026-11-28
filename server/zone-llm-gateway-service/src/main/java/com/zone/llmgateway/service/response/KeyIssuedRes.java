package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record KeyIssuedRes(Long id, String name, Long routeId, String plaintext, String keyDisplay, String owner) {
}

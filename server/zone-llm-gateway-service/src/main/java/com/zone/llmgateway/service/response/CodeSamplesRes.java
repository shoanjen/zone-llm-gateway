package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record CodeSamplesRes(String curl, String python, String node) {
}

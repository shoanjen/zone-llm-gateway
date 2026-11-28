package com.zone.llmgateway.service.response;

/** 删除确认出参（写端点出参非空：资源已删，返回标识+类型）。 */
public record DeletedRes(Long id, String resourceType) {
}

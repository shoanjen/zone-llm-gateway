package com.zone.llmgateway.service.response;

/**
 * 出参契约（字段名=前端 JSON 契约）。
 */
public record RouteRes(Long id, String alias, String name, Integer maxFailover, Integer status, String remark,
                       java.util.List<RouteTargetRes> targets, Long refCount) {
}

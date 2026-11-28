package com.zone.llmgateway.domain.repository;

/**
 * 通用分页查询参数（keyword 模糊匹配，匹配列由各仓储定义；入参对象化规约）。
 */
public record PageQuery(long page, long size, String keyword) {
}

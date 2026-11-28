package com.zone.llmgateway.domain.repository;

import java.util.List;

/**
 * 分页查询结果（领域契约，替代 MP Page 泄漏到上层）。
 */
public record PageResult<T>(List<T> records, long total) {
}

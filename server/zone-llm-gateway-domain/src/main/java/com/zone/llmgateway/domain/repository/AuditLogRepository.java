package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.AuditLog;

/**
 * 审计日志仓储（FR-12）。
 */
public interface AuditLogRepository {

    PageResult<AuditLog> page(long page, long size);

    /**
     * 落库一条审计记录（createdAt 由实现侧补齐；入参对象化=实体直载）。
     */
    void record(AuditLog entry);
}

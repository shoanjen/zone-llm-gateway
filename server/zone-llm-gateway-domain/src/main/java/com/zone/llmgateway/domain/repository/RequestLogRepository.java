package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.RequestLog;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 请求日志仓储（FR-26 / spec admin-api R5）。
 */
public interface RequestLogRepository {

    PageResult<RequestLog> page(LogQuery q);

    RequestLog findByTraceId(String traceId);

    /**
     * 时间区间明细（聚合跑批/统计复用）。
     */
    List<RequestLog> listByCreatedAtRange(LocalDateTime start, LocalDateTime end);

    /**
     * 列表查询条件（多维过滤 + 分页）。
     */
    record LogQuery(long page, long size, Long appId, String alias, Long channelId,
                    String status, String traceId, LocalDateTime start, LocalDateTime end) {
    }
}

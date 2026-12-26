package com.zone.llmgateway.domain.repository;

import java.time.LocalDateTime;

/**
 * 审计分页筛选（批 4，data-model §5）：全参数可选（null=不过滤）；
 * 时间窗与 size 钳制在 service 层裁决（跨度 ≤92 天、size 钳 100），仓储原样执行。
 *
 * @param from         起始（含）
 * @param to           截止（含）
 * @param actor        操作者名精确（含 SYSTEM 作业名）；null=全部
 * @param action       动作精确；null=全部
 * @param resourceType 资源类型精确；null=全部
 * @param resourceId   资源定位精确；null=全部
 * @param result       OK / FAIL；null=全部
 * @param keyword      关键词模糊（summary/resource_id/actor_name/code LIKE）；null=不过滤
 * @param page         页码（1 起）
 * @param size         页大小（service 钳 100）
 */
public record AuditPageQuery(
        LocalDateTime from,
        LocalDateTime to,
        String actor,
        String action,
        String resourceType,
        String resourceId,
        String result,
        String keyword,
        long page,
        long size) {
}

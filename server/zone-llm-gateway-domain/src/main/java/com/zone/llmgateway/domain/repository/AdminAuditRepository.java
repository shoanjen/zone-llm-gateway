package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.AuditRecord;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 审计台账仓储（批 4）：只增写入 + 范围查询 + 保留期批删。
 * 无应用层 UPDATE/DELETE 单条路径（FR-002 只增不变式）。
 */
public interface AdminAuditRepository {

    /**
     * 微批写入（Recorder 每轮至多 batch-size 条；插入失败由 Recorder 兜底计数，不影响业务）。
     *
     * @param records 审计行（summary 已掩码）
     */
    void batchInsert(List<AuditRecord> records);

    /**
     * 按 id 查单条（明细全量）；不存在返回 null。
     *
     * @param id 审计行 id
     * @return 行或 null
     */
    AuditRecord findById(Long id);

    /**
     * 筛选分页（时间倒序 + id 次键稳定排序）。
     *
     * @param query 筛选参数（全可选）
     * @return 分页结果
     */
    PageResult<AuditRecord> pageByFilter(AuditPageQuery query);

    /**
     * 时间窗内总行数（导出护栏 5 万的判定源；与 pageByFilter 同筛选口径）。
     *
     * @param from 起始（含）
     * @param to   截止（含）
     * @return 行数
     */
    long countByIdRange(LocalDateTime from, LocalDateTime to);

    /**
     * 保留期批删（唯授权删除路径）：删 created_at &lt; before 的至多 limit 条。
     *
     * @param before 截止时刻（不含）
     * @param limit  单批上限（5000）
     * @return 本批实际删除条数（0=清理完成）
     */
    long deleteOlderBatch(LocalDateTime before, int limit);
}

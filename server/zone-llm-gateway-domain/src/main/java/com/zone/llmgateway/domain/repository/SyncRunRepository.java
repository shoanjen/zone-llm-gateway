package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.SyncRun;

/**
 * 通讯录同步历史仓储。
 */
public interface SyncRunRepository {

    /**
     * 落一条同步报告并回写自增 id。
     *
     * @param run 同步报告实体
     */
    void save(SyncRun run);

    /**
     * 分页查询同步历史（sourceType 传 null 查全部；size 钳制由实现执行）。
     *
     * @param sourceType 来源常量或 null
     * @param q          分页参数
     * @return 分页结果
     */
    PageResult<SyncRun> page(String sourceType, PageQuery q);
}

package com.zone.llmgateway.domain.gateway;

import com.zone.llmgateway.domain.valueobject.AuditEntry;

/**
 * 审计发射端口（批 4，research D3）：切面/认证链只管投递，队列微批落库在基础设施侧实现。
 * 审计故障不得阻断业务（FR-004）——实现必须非阻塞，队列满时丢弃并计数。
 */
public interface AuditSink {

    /**
     * 非阻塞投递一条审计条目（队列满即丢弃计数，不抛出不阻塞调用方）。
     *
     * @param entry 掩码后的审计条目
     */
    void record(AuditEntry entry);

    /**
     * 累计丢弃条数（启用位关闭时的「仅计数」也并入此口径），供监控快照 droppedAudits 观测。
     *
     * @return 丢弃总数
     */
    long droppedCount();
}

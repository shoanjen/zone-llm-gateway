package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.valueobject.ConfigSnapshot;

/**
 * 网关配置快照仓储（FR-07 热生效）：基础设施实现（Caffeine 5s TTL + admin 写操作主动失效），
 * 返回已解引用凭据的领域快照。
 */
public interface GatewayConfigRepository {

    ConfigSnapshot snapshot();

    /**
     * admin 写操作后主动失效（5s TTL 兜底热更新）。
     */
    void invalidate();
}

package com.zone.llmgateway.domain.event;

/**
 * 配置失效事件：管理面写操作后发布，基础设施监听清配置快照缓存（FR-07 热生效）。
 */
public record ConfigInvalidated() {
}

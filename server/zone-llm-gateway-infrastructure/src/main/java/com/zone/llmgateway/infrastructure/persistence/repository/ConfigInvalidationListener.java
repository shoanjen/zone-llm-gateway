package com.zone.llmgateway.infrastructure.persistence.repository;

import com.zone.llmgateway.domain.event.ConfigInvalidated;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 配置失效事件监听：admin 写操作后清配置快照缓存（5s TTL 兜底）。
 */
@Component
@RequiredArgsConstructor
public class ConfigInvalidationListener {

    private final GatewayConfigRepository configRepository;

    @EventListener
    public void onConfigInvalidated(ConfigInvalidated event) {
        configRepository.invalidate();
    }
}

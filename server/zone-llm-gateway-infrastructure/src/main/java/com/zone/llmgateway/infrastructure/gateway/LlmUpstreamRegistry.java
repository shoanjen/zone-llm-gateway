package com.zone.llmgateway.infrastructure.gateway;

import com.zone.llmgateway.domain.gateway.LlmUpstream;
import com.zone.llmgateway.domain.gateway.UpstreamRegistry;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 上游适配器注册表：按 provider 字符串路由到对应实现。
 */
@Component
public class LlmUpstreamRegistry implements UpstreamRegistry {

    private final Map<String, LlmUpstream> registry = new HashMap<>();

    public LlmUpstreamRegistry(List<LlmUpstream> adapters) {
        for (LlmUpstream adapter : adapters) {
            registry.put(adapter.provider(), adapter);
        }
    }

    public Optional<LlmUpstream> get(String provider) {
        return Optional.ofNullable(registry.get(provider));
    }

    /**
     * 已注册适配器类型集合（厂商 adapter 字段白名单来源，避免第二份硬编码清单）。
     */
    public Set<String> keys() {
        return Set.copyOf(registry.keySet());
    }
}

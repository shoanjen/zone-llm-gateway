package com.zone.llmgateway.service.converter;

import com.zone.llmgateway.domain.entity.Provider;
import com.zone.llmgateway.service.response.ProviderRes;
import org.springframework.stereotype.Component;

/**
 * Provider 实体 → 厂商 Res。
 */
@Component
public class ProviderConverter {

    public ProviderRes toRes(Provider p) {
        return new ProviderRes(p.getId(), p.getCode(), p.getDisplayName(), p.getAdapter(), p.getBaseUrl(),
                p.getEnvKey(), p.getStatus(), p.isEnabled(), p.getRemark(), p.getCreatedAt(), p.getUpdatedAt());
    }
}

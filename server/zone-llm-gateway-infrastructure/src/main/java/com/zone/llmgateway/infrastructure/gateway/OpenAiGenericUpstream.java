package com.zone.llmgateway.infrastructure.gateway;

import org.springframework.stereotype.Component;

/**
 * 通用 OpenAI 兼容端点适配（provider=openai_compat）：base_url 由渠道/厂商记录指定，
 * 供未内置专属适配的厂商（OpenRouter、月之暗面等 OpenAI 兼容端点）复用。
 */
@Component
public class OpenAiGenericUpstream extends OpenAiCompatUpstream {

    @Override
    public String provider() {
        return "openai_compat";
    }
}

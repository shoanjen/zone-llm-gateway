package com.zone.llmgateway.infrastructure.gateway;

import org.springframework.stereotype.Component;

/**
 * DeepSeek 适配（OpenAI 兼容端点 base https://api.deepseek.com）。
 */
@Component
public class DeepseekUpstream extends OpenAiCompatUpstream {

    @Override
    public String provider() {
        return "deepseek";
    }
}

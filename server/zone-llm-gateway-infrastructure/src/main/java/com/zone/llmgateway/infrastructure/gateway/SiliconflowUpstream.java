package com.zone.llmgateway.infrastructure.gateway;

import org.springframework.stereotype.Component;

/**
 * SiliconFlow 适配（OpenAI 兼容端点 base https://api.siliconflow.cn/v1）。
 */
@Component
public class SiliconflowUpstream extends OpenAiCompatUpstream {

    @Override
    public String provider() {
        return "siliconflow";
    }
}

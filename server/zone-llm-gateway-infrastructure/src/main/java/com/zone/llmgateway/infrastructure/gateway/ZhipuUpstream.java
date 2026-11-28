package com.zone.llmgateway.infrastructure.gateway;

import org.springframework.stereotype.Component;

/**
 * 智谱 BigModel 适配（OpenAI 兼容端点 base https://open.bigmodel.cn/api/paas/v4）。
 */
@Component
public class ZhipuUpstream extends OpenAiCompatUpstream {

    @Override
    public String provider() {
        return "zhipu";
    }
}

package com.zone.llmgateway.service.service;

/**
 * Playground 虚拟应用基础种子（全新安装可用性）：Playground 页面依赖 app_code=playground
 * 的虚拟应用归属调用，代码假设其存在；本用例保证每次启动检查、缺失即补建。
 */
public interface PlaygroundSeedAppService {

    /**
     * 确保 Playground 虚拟应用存在：缺失 → 经应用服务补建；已存在 → 跳过。
     *
     * @return true=本次补建；false=已存在跳过
     */
    boolean ensurePlaygroundApp();
}

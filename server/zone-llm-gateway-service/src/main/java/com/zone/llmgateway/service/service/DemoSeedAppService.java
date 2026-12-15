package com.zone.llmgateway.service.service;

/**
 * 演示数据导入用例（全新安装可用性）：demo- 前缀一套厂商/渠道/模型/路由/应用，
 * 全部走内置 mock 上游（零外部请求、零费用）；经既有应用服务创建，幂等可重入。
 */
public interface DemoSeedAppService {

    /**
     * 导入演示数据（幂等）：demo-mock 厂商已存在 → 整体跳过；全新 → 厂商→渠道→模型→路由→候选→应用顺序创建。
     *
     * @return true=本次创建；false=已存在跳过
     */
    boolean importDemo();
}

package com.zone.llmgateway.domain.gateway;

import java.util.Optional;
import java.util.Set;

/**
 * 上游适配器注册表（防腐接口）：adapter → 实现。基础设施以 Spring Bean 注册表实现；
 * 渠道生效状态判定与厂商管理页 adapter 白名单都经此接口查询。
 */
public interface UpstreamRegistry {

    /**
     * 取 provider 的适配器实现；未注册返回 empty（渠道视同待配置）。
     *
     * @param adapter 适配器标识
     * @return 适配器实现，未注册为 empty
     */
    Optional<LlmUpstream> get(String adapter);

    /**
     * 已注册 adapter 全集（厂商管理 adapter 白名单数据源）。
     *
     * @return 已注册 adapter 标识集合
     */
    Set<String> keys();
}

package com.zone.llmgateway.domain.gateway;

import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.valueobject.BudgetDecision;

/**
 * 预算硬停判定端口（批 3a D3/D5）：应用层→团队层两道独立判定；
 * 实现方负责配置缓存与用量快照——**未设预算/未开硬停时热路径零新增查询**（SC-006 契约）。
 */
public interface BudgetGuard {

    /**
     * 判定请求是否被预算硬停拦截。
     *
     * @param app 认证上下文中的应用（预算列随行）
     * @return null=放行；非 null=命中（项目层优先于团队层）
     */
    BudgetDecision blockingFor(App app);
}

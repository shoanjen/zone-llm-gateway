package com.zone.llmgateway.domain.gateway;

import java.math.BigDecimal;

/**
 * 用量快照查询端口（批 3a D3/D4）：预算月成本与密钥日 token 的统一读面——
 * 数据源自日账聚合（滞后≤1 分钟），实现方负责短缓存与降级。
 */
public interface UsageSnapshotQuery {

    /** 预算对象类型：团队 */
    String TARGET_TEAM = "TEAM";
    /** 预算对象类型：项目（应用） */
    String TARGET_APP = "APP";

    /**
     * 目标对象自然月已用成本（元）。
     *
     * @param targetType TARGET_TEAM / TARGET_APP
     * @param targetId   团队或应用 id
     * @return 月成本合计（无数据=0）
     */
    BigDecimal monthCost(String targetType, long targetId);

    /**
     * 密钥当日已用 token（日账口径，滞后≤1 分钟）。
     *
     * @param keyId 密钥 id
     * @return 当日 token 合计（无数据=0）
     */
    long dayTokensForKey(long keyId);

    /**
     * 预算对象配置变更后失效缓存（提高预算/关闭硬停最快下一请求恢复）。
     *
     * @param targetType TARGET_TEAM / TARGET_APP
     * @param targetId   团队或应用 id
     */
    void invalidate(String targetType, long targetId);

    /**
     * 密钥限额变更后失效当日 token 快照。
     *
     * @param keyId 密钥 id
     */
    void invalidateKey(long keyId);
}

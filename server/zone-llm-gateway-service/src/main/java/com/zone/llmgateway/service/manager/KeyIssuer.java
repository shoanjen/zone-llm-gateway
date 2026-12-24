package com.zone.llmgateway.service.manager;

import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.service.response.KeyIssuedRes;

/**
 * 密钥签发核心（批 3b D10）：自 AppAdminServiceImpl 提炼的可复用业务能力组件——
 * 归一名称/属主规则、盐与哈希生成、落库、一次性明文回执；门户即时签发与审批领取共用单一路径。
 */
public interface KeyIssuer {

    /**
     * 按参数签发一把密钥（不做审批门槛判定——门槛在调用方）。
     *
     * @param appId 项目 id
     * @param name 密钥名（未归一）
     * @param owner 归属人文本（可空）
     * @param routeId 路由覆盖（可空）
     * @param expireAt 过期（可空）
     * @param qpmLimit/concurrencyLimit/dailyTokenQuota 限额（可空=不设限）
     * @param ownerMemberId 归属成员（系统路径可空）
     * @param createdBy 创建来源标记（如 approval:{id}）
     * @return 含一次性明文的回执
     */
    KeyIssuedRes issue(long appId, String name, String owner, Long routeId, java.time.LocalDateTime expireAt,
                       Integer qpmLimit, Integer concurrencyLimit, Long dailyTokenQuota,
                       Long ownerMemberId, Long issuedByMemberId, String createdBy);
}

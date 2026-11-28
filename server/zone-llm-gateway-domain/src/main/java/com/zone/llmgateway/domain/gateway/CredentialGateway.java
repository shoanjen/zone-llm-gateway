package com.zone.llmgateway.domain.gateway;

import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.App;

import java.util.Optional;

/**
 * 数据面凭据校验防腐接口（data-plane spec R4）：
 * 前缀探测缩小候选 → 哈希常量时间校验 → 密钥状态/有效期 → 应用存在性。
 * 实现方（infrastructure）负责 500ms 微缓存与禁用主动失效；判定规则由 ApiKey/App 实体承担。
 */
public interface CredentialGateway {

    /**
     * 明文密钥校验。规则：前缀不符/哈希不匹配/禁用/过期/应用缺失一律 empty（防枚举）。
     */
    Optional<CredentialView> lookup(String plaintextKey);

    /**
     * 空闲更新 last_used_at（实现方 30s 节流，失败不影响主流程）。
     */
    void touchLastUsed(ApiKey apiKey);

    /**
     * 明文 → 缓存键（SHA-256，不落明文）。
     */
    String cacheKeyOf(String plaintext);

    /**
     * 禁用/删除密钥后显式失效缓存（配合 500ms TTL 双保险）。
     */
    void invalidate(String cacheKey);

    /**
     * 校验通过的凭据视图：密钥 + 所属应用（均已过实体可用性规则）。
     */
    record CredentialView(App app, ApiKey apiKey) {
    }
}

package com.zone.llmgateway.infrastructure.gateway;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zone.llmgateway.common.util.ApiKeyManager;
import com.zone.llmgateway.domain.gateway.CredentialGateway;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import com.zone.llmgateway.domain.valueobject.ConfigSnapshot;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApiKeyDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwApiKeyMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwApiKeyTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 数据面凭据校验实现（FR-03 / spec data-plane R4）：
 * Bearer sk-llm-* → 前缀探测缩小候选 → SHA-256(salt+key) 常量时间校验 → 密钥状态/有效期 → 应用存在性。
 * 缓存键 = SHA-256(明文)，TTL 500ms（保证禁用 ≤1s 生效），禁用时可显式失效。
 * 无效/禁用/过期统一 empty（防枚举；错误语义由应用层统一抛出）。
 */
@Service
@RequiredArgsConstructor
public class CredentialGatewayImpl implements CredentialGateway {

    private final GwApiKeyMapper apiKeyMapper;
    private final GatewayConfigRepository configRepository;

    private final Cache<String, Optional<CredentialView>> cache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMillis(500))
            .maximumSize(10_000)
            .build();

    @Override
    public Optional<CredentialView> lookup(String plaintextKey) {
        if (plaintextKey == null || plaintextKey.length() < 12) {
            // 过短 key 取不到 12 位前缀索引：按无效密钥处理（spec data-plane R4 防枚举），绝不 500
            return Optional.empty();
        }
        String cacheKey = cacheKeyOf(plaintextKey);
        return cache.get(cacheKey, k -> load(plaintextKey));
    }

    @Override
    public void touchLastUsed(com.zone.llmgateway.domain.entity.ApiKey apiKey) {
        try {
            if (apiKey.getLastUsedAt() == null
                    || apiKey.getLastUsedAt().isBefore(LocalDateTime.now().minusSeconds(30))) {
                GwApiKeyDO patch = new GwApiKeyDO();
                patch.setId(apiKey.getId());
                patch.setLastUsedAt(LocalDateTime.now());
                apiKeyMapper.updateById(patch);
            }
        } catch (Exception ignore) {
            // last_used_at 更新失败不影响主流程
        }
    }

    @Override
    public String cacheKeyOf(String plaintext) {
        return ApiKeyManager.hash("cache", plaintext);
    }

    /**
     * 禁用/删除密钥后显式失效缓存（配合 500ms TTL 双保险）。
     */
    @Override
    public void invalidate(String cacheKey) {
        if (cacheKey != null) {
            cache.invalidate(cacheKey);
        }
    }

    private Optional<CredentialView> load(String plaintextKey) {
        // key_prefix 存 确定性头12位+尾4位（16 字符），头 12 位可作探测索引，候选极少
        String head = plaintextKey.substring(0, 12);
        List<GwApiKeyDO> candidates = apiKeyMapper.selectList(new LambdaQueryWrapper<GwApiKeyDO>()
                .likeRight(GwApiKeyDO::getKeyPrefix, head));
        for (GwApiKeyDO apiKeyDo : candidates) {
            var apiKey = GwApiKeyTranslator.toEntity(apiKeyDo);
            if (apiKey.matches(plaintextKey)) {
                if (!apiKey.usableAt(LocalDateTime.now())) {
                    return Optional.empty();
                }
                ConfigSnapshot snap = configRepository.snapshot();
                var app = snap.apps().get(apiKey.getAppId());
                if (app == null) {
                    return Optional.empty();
                }
                return Optional.of(new CredentialView(app, apiKey));
            }
        }
        return Optional.empty();
    }
}

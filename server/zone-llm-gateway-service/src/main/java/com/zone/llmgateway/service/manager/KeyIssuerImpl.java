package com.zone.llmgateway.service.manager;

import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.common.util.ApiKeyManager;
import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.RouteRepository;
import com.zone.llmgateway.service.converter.ApiKeyConverter;
import com.zone.llmgateway.service.response.KeyIssuedRes;
import com.zone.middleware.common.exception.ZoneBusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 密钥签发核心实现（批 3b D10）：门户即时签发与审批领取共用；明文仅回执一次。
 */
@Component
@RequiredArgsConstructor
public class KeyIssuerImpl implements KeyIssuer {

    private final ApiKeyRepository apiKeyRepository;
    private final RouteRepository routeRepository;
    private final ApiKeyConverter apiKeyConverter;

    @Override
    public KeyIssuedRes issue(long appId, String name, String owner, Long routeId, LocalDateTime expireAt,
                              Integer qpmLimit, Integer concurrencyLimit, Long dailyTokenQuota,
                              Long ownerMemberId, Long issuedByMemberId, String createdBy) {
        if ((qpmLimit != null && qpmLimit < 1) || (concurrencyLimit != null && concurrencyLimit < 1)
                || (dailyTokenQuota != null && dailyTokenQuota < 1)) {
            throw new ZoneBusinessException(GatewayBizError.KEY_LIMIT_INVALID, "密钥限额须为正数或置空（不设限）");
        }
        if (owner != null && !owner.isBlank()) {
            try {
                ApiKey.assertOwnerValid(owner.trim());
            } catch (IllegalStateException ise) {
                throw new ZoneBusinessException(com.zone.middleware.common.error.BusinessError.PARAM_INVALID, ise.getMessage());
            }
        }
        String plaintext = ApiKeyManager.generate();
        ApiKey key = new ApiKey();
        key.setAppId(appId);
        key.setName(ApiKey.normalizeName(name));
        if (owner != null && !owner.isBlank()) {
            key.setOwner(owner.trim());
        }
        key.setSalt(ApiKeyManager.newSalt());
        key.setKeyHash(ApiKeyManager.hash(key.getSalt(), plaintext));
        key.setKeyPrefix(plaintext.substring(0, 12) + plaintext.substring(plaintext.length() - 4));
        key.setStatus(1);
        key.setExpireAt(expireAt);
        key.setQpmLimit(qpmLimit);
        key.setConcurrencyLimit(concurrencyLimit);
        key.setDailyTokenQuota(dailyTokenQuota);
        if (routeId != null) {
            Route r = routeRepository.requireById(routeId);
            if (!r.isEnabled()) {
                throw new ZoneBusinessException(GatewayBizError.ROUTE_NOT_FOUND, "route not found or disabled: " + routeId);
            }
            key.setRouteId(routeId);
        }
        key.setCreatedBy(createdBy);
        key.setOwnerMemberId(ownerMemberId);
        key.setIssuedByMemberId(issuedByMemberId);
        key.setCreatedAt(LocalDateTime.now());
        apiKeyRepository.save(key);
        return apiKeyConverter.issued(key, plaintext);
    }
}

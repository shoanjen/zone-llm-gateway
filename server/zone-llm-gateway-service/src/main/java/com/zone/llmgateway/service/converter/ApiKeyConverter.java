package com.zone.llmgateway.service.converter;

import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.service.response.ApiKeyRes;
import com.zone.llmgateway.service.response.KeyIssuedRes;
import org.springframework.stereotype.Component;

/**
 * ApiKey 实体 → 密钥 Res（明文仅签发 Res 承载一次）。
 */
@Component
public class ApiKeyConverter {

    public ApiKeyRes toRes(ApiKey k, Route boundRoute) {
        return toRes(k, boundRoute, null, null);
    }

    /** 归属富化形态：ownerDisplay（成员名优先）+ issuedBy（操作成员）。 */
    public ApiKeyRes toRes(ApiKey k, Route boundRoute, String ownerDisplay, String issuedBy) {
        return new ApiKeyRes(k.getId(), k.getAppId(), k.getName(), display(k), k.getStatus(), k.getRouteId(),
                boundRoute == null ? null : boundRoute.getAlias(),
                boundRoute == null ? null : boundRoute.getName(),
                k.getOwner(), k.getExpireAt(), k.getLastUsedAt(), k.getCreatedAt(),
                k.getOwnerMemberId(),
                k.getOwnerMemberId() != null ? ownerDisplay : (k.getOwner() == null || k.getOwner().isBlank() ? null : k.getOwner()),
                issuedBy,
                k.getQpmLimit(), k.getConcurrencyLimit(), k.getDailyTokenQuota());
    }

    public KeyIssuedRes issued(ApiKey k, String plaintext) {
        return new KeyIssuedRes(k.getId(), k.getName(), k.getRouteId(), plaintext, display(k), k.getOwner());
    }

    /**
     * key_prefix（头12+尾4拼接）→ 展示 head…tail（与原 formatDisplay 逐字一致）。
     */
    private String display(ApiKey k) {
        String stored = k.getKeyPrefix();
        if (stored == null || stored.length() < 17) {
            return stored;
        }
        return stored.substring(0, 12) + "…" + stored.substring(12);
    }
}

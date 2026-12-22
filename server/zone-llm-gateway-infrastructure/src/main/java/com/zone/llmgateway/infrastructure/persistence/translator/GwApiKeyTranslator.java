package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApiKeyDO;

/**
 * DO ↔ 领域实体转换器：GwApiKeyDO ↔ ApiKey（字段一一对应，与 service 层 Assembler 严格分开）。
 */
public final class GwApiKeyTranslator {

    private GwApiKeyTranslator() {
    }

    public static ApiKey toEntity(GwApiKeyDO d) {
        if (d == null) return null;
        ApiKey e = new ApiKey();
        e.setId(d.getId());
        e.setAppId(d.getAppId());
        e.setRouteId(d.getRouteId());
        e.setName(d.getName());
        e.setOwner(d.getOwner());
        e.setKeyPrefix(d.getKeyPrefix());
        e.setSalt(d.getSalt());
        e.setKeyHash(d.getKeyHash());
        e.setStatus(d.getStatus());
        e.setExpireAt(d.getExpireAt());
        e.setLastUsedAt(d.getLastUsedAt());
        e.setCreatedAt(d.getCreatedAt());
        e.setCreatedBy(d.getCreatedBy());
        e.setOwnerMemberId(d.getOwnerMemberId());
        e.setQpmLimit(d.getQpmLimit());
        e.setConcurrencyLimit(d.getConcurrencyLimit());
        e.setDailyTokenQuota(d.getDailyTokenQuota());
        e.setIssuedByMemberId(d.getIssuedByMemberId());
        return e;
    }

    public static GwApiKeyDO toDo(ApiKey e) {
        if (e == null) return null;
        GwApiKeyDO d = new GwApiKeyDO();
        d.setId(e.getId());
        d.setAppId(e.getAppId());
        d.setRouteId(e.getRouteId());
        d.setName(e.getName());
        d.setOwner(e.getOwner());
        d.setKeyPrefix(e.getKeyPrefix());
        d.setSalt(e.getSalt());
        d.setKeyHash(e.getKeyHash());
        d.setStatus(e.getStatus());
        d.setExpireAt(e.getExpireAt());
        d.setLastUsedAt(e.getLastUsedAt());
        d.setCreatedAt(e.getCreatedAt());
        d.setCreatedBy(e.getCreatedBy());
        d.setOwnerMemberId(e.getOwnerMemberId());
        d.setQpmLimit(e.getQpmLimit());
        d.setConcurrencyLimit(e.getConcurrencyLimit());
        d.setDailyTokenQuota(e.getDailyTokenQuota());
        d.setIssuedByMemberId(e.getIssuedByMemberId());
        return d;
    }
}

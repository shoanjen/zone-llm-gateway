package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.Provider;

/**
 * 厂商主数据仓储（gw_provider）。
 */
public interface ProviderRepository {

    PageResult<Provider> page(PageQuery q);

    Provider requireById(Long id);

    boolean existsByCode(String code);

    void save(Provider provider);

    void update(Provider patch);

    void deleteById(Long id);

    /**
     * 渠道引用计数（删除保护）。
     */
    long countChannelRefs(String providerCode);
}

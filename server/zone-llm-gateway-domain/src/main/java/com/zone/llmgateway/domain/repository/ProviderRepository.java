package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.Provider;

/**
 * 厂商主数据仓储（gw_provider）。
 */
public interface ProviderRepository {

    /**
     * 厂商分页：keyword 模糊匹配名称/编码/adapter/baseUrl，id 升序。
     *
     * @param q 分页查询参数
     * @return 分页结果
     */
    PageResult<Provider> page(PageQuery q);

    /**
     * 按主键查厂商，必须存在。
     *
     * @param id 厂商 id
     * @return 厂商实体
     * @throws com.zone.middleware.common.exception.ZoneBusinessException id 不存在时抛出（DATA_NOT_FOUND，管理面翻译为 BIZ-4004）
     */
    Provider requireById(Long id);

    /**
     * 厂商编码是否已存在。
     *
     * @param code 厂商编码
     * @return true=已存在
     */
    boolean existsByCode(String code);

    /**
     * 新增厂商并回写自增 id。
     *
     * @param provider 厂商实体
     */
    void save(Provider provider);

    /**
     * 部分更新（null 字段不落）。
     *
     * @param patch 含 id 的待更新字段
     */
    void update(Provider patch);

    /**
     * 按 id 删除厂商。
     *
     * @param id 厂商 id
     */
    void deleteById(Long id);

    /**
     * 渠道引用计数（删除保护）。
     *
     * @param providerCode 厂商编码
     * @return 引用该厂商的渠道数
     */
    long countChannelRefs(String providerCode);
}

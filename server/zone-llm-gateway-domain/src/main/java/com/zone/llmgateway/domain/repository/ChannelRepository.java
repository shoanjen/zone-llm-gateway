package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.Channel;

import java.util.List;

/**
 * 渠道聚合仓储（gw_channel）。
 */
public interface ChannelRepository {

    /**
     * 渠道分页：keyword 模糊匹配编码/名称/厂商/baseUrl，id 升序。
     *
     * @param q 分页查询参数
     * @return 分页结果
     */
    PageResult<Channel> page(PageQuery q);

    /**
     * 全部渠道，无则空列表。
     *
     * @return 渠道列表，无则空列表
     */
    List<Channel> findAll();

    /**
     * 按主键查渠道，必须存在。
     *
     * @param id 渠道 id
     * @return 渠道实体
     * @throws com.zone.middleware.common.exception.ZoneBusinessException id 不存在时抛出（DATA_NOT_FOUND，管理面翻译为 BIZ-4004）
     */
    Channel requireById(Long id);

    /**
     * 渠道编码是否已存在。
     *
     * @param code 渠道编码
     * @return true=已存在
     */
    boolean existsByCode(String code);

    /**
     * 新增渠道并回写自增 id。
     *
     * @param channel 渠道实体
     */
    void save(Channel channel);

    /**
     * 部分更新（null 字段不落）。
     *
     * @param patch 含 id 的待更新字段
     */
    void update(Channel patch);

    /**
     * 按 id 删除渠道。
     *
     * @param id 渠道 id
     */
    void deleteById(Long id);
}

package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.Channel;

import java.util.List;

/**
 * 渠道聚合仓储（gw_channel）。
 */
public interface ChannelRepository {

    PageResult<Channel> page(PageQuery q);

    List<Channel> findAll();

    Channel requireById(Long id);

    boolean existsByCode(String code);

    void save(Channel channel);

    void update(Channel patch);

    void deleteById(Long id);
}

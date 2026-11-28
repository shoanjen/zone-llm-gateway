package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.Model;

import java.util.List;

/**
 * 模型仓储（gw_model）。
 */
public interface ModelRepository {

    List<Model> findByChannel(Long channelId);

    List<Model> findAll();

    Model requireById(Long id);

    void save(Model model);

    void update(Model patch);

    void deleteById(Long id);

    void deleteByChannel(Long channelId);
}

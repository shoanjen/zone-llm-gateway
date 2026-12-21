package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.Model;

import java.util.List;
import java.util.Map;

/**
 * 模型仓储（gw_model）。
 */
public interface ModelRepository {

    /**
     * 查渠道下全部模型，无则空列表。
     *
     * @param channelId 渠道 id
     * @return 模型列表，无则空列表
     */
    List<Model> findByChannel(Long channelId);

    /**
     * 渠道下模型分页（keyword 模型名模糊、capability 精确过滤；size 钳制由实现保持）。
     *
     * @param q 分页查询（渠道 id 必填，keyword/capability 可空）
     * @return 分页结果（records/total）
     */
    PageResult<Model> pageByChannel(ModelPageQuery q);

    /**
     * 各渠道模型计数（渠道表格「模型 N」列，一次取全）。
     *
     * @return channelId → 模型数（无模型的渠道不在 Map 中）
     */
    Map<Long, Long> countByChannel();

    /**
     * 单渠道模型计数（create/update/clone 响应回显「模型 N」）。
     *
     * @param channelId 渠道 id
     * @return 模型数，无则 0
     */
    long countByChannelId(Long channelId);

    /**
     * 全部模型，无则空列表。
     *
     * @return 模型列表，无则空列表
     */
    List<Model> findAll();

    /**
     * 按主键查模型，必须存在。
     *
     * @param id 模型 id
     * @return 模型实体
     * @throws com.zone.middleware.common.exception.ZoneBusinessException id 不存在时抛出（DATA_NOT_FOUND，管理面翻译为 BIZ-4004）
     */
    Model requireById(Long id);

    /**
     * 新增模型并回写自增 id。
     *
     * @param model 模型实体
     */
    void save(Model model);

    /**
     * 部分更新（null 字段不落）。
     *
     * @param patch 含 id 的待更新字段
     */
    void update(Model patch);

    /**
     * 按 id 删除模型。
     *
     * @param id 模型 id
     */
    void deleteById(Long id);

    /**
     * 删除渠道下全部模型。
     *
     * @param channelId 渠道 id
     */
    void deleteByChannel(Long channelId);

    /**
     * 模型分页查询参数（渠道 id 必填；keyword 模型名模糊、capability 精确，均可空）。
     */
    record ModelPageQuery(Long channelId, long page, long size, String keyword, String capability) {
    }

    /**
     * 按 id 查模型；不存在返回 empty（门户模型目录）。
     *
     * @param id 模型 id
     * @return 模型
     */
    java.util.Optional<Model> findById(Long id);
}

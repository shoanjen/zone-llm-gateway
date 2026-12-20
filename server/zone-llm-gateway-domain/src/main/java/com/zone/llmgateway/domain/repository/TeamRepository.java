package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.Team;

import java.util.List;

/**
 * 团队仓储。
 */
public interface TeamRepository {

    /**
     * 分页查询（keyword 模糊命中 code/name；size 钳制由实现执行）。
     *
     * @param q 分页参数
     * @return 分页结果
     */
    PageResult<Team> page(PageQuery q);

    /**
     * 全量启用团队（项目归属选择器/拼装用）。
     *
     * @return 团队列表
     */
    List<Team> findAll();

    /**
     * 按编码查团队；不存在返回 null。
     *
     * @param code 团队编码
     * @return 团队或 null
     */
    Team findByCode(String code);

    /**
     * 按 id 查团队；不存在返回 null。
     *
     * @param id 团队 id
     * @return 团队或 null
     */
    Team findById(long id);

    /**
     * 新增团队并回写自增 id。
     *
     * @param team 团队实体
     */
    void save(Team team);

    /**
     * 更新团队（名称/状态等）。
     *
     * @param team 团队实体（须带 id）
     */
    void update(Team team);

    /**
     * 按 id 批量查团队（页内名称拼装，research D10）。
     *
     * @param ids 团队 id 集合
     * @return 命中团队列表
     */
    List<Team> findByIds(List<Long> ids);

    /**
     * 删除团队（调用方保证删除守卫已通过）。
     *
     * @param id 团队 id
     */
    void delete(long id);
}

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

    /**
     * 批 3a：设置/清除团队预算（三列显式覆盖；limit null=解限）。
     *
     * @param id 团队 id
     * @param limit 月度预算金额（null=未设）
     * @param alertPct 阈值百分比
     * @param hardStop 硬停 1/0
     */
    void setBudget(long id, java.math.BigDecimal limit, Integer alertPct, Integer hardStop);

    /**
     * 按来源+外部部门 id 查同步团队（幂等锚点，US6）。
     *
     * @param source     来源常量
     * @param externalId 外部部门 id
     * @return 团队或 null
     */
    Team allBySourceAndExternalId(String source, String externalId);

    /**
     * 某来源的全部团队（离职比对基准）。
     *
     * @param source 来源常量
     * @return 团队列表
     */
    List<Team> listBySource(String source);
}

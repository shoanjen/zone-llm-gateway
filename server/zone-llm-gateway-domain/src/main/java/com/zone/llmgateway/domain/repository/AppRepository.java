package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.App;

import java.util.List;

/**
 * 应用聚合仓储（gw_app）。
 */
public interface AppRepository {

    /**
     * 按主键查应用；不存在返回 null。
     *
     * @param id 应用 id
     * @return 应用实体或 null
     */
    App findById(Long id);

    /**
     * 必须存在，不存在抛 ZoneBusinessException(DATA_NOT_FOUND)，由全局异常处理器翻译为标准错误码。
     *
     * @param id 应用 id
     * @return 应用实体
     * @throws com.zone.middleware.common.exception.ZoneBusinessException id 不存在时抛出（DATA_NOT_FOUND，管理面翻译为 BIZ-4004）
     */
    App requireById(Long id);

    /**
     * 应用分页：keyword 模糊匹配名称/编码，id 升序。
     *
     * @param q 分页查询参数
     * @return 分页结果
     */
    PageResult<App> page(PageQuery q);

    /**
     * 全部应用，无则空列表。
     *
     * @return 应用列表，无则空列表
     */
    List<App> findAll();

    /**
     * 应用编码是否已存在。
     *
     * @param appCode 应用编码
     * @return true=已存在
     */
    boolean existsByAppCode(String appCode);

    /**
     * 新增应用并回写自增 id。
     *
     * @param app 应用实体
     */
    void save(App app);

    /**
     * 部分更新（null 字段不落）。
     *
     * @param patch 含 id 的待更新字段
     */
    void update(App patch);

    /**
     * 按 id 删除应用。
     *
     * @param id 应用 id
     */
    void deleteById(Long id);

    /**
     * 设置/清除应用默认路由（routeId=null 清除）。
     *
     * @param id 应用 id
     * @param routeId 路由 id，null 清除
     */
    void setDefaultRoute(Long id, Long routeId);

    /**
     * 批 3a：设置/清除项目预算（三列显式覆盖；limit null=解限，updateById 的 NOT_NULL 策略清不掉故独立方法）。
     *
     * @param id 应用 id
     * @param limit 月度预算金额（null=未设）
     * @param alertPct 阈值百分比
     * @param hardStop 硬停 1/0
     */
    void setBudget(Long id, java.math.BigDecimal limit, Integer alertPct, Integer hardStop);

    /**
     * 批 3b：设置审批门槛（两列显式覆盖；null=关闭该门槛语义由调用方给 0/1，此处原值落库）。
     *
     * @param id 应用 id
     * @param keyIssue 签发需审批 1/0
     * @param quotaIncrease 提额需审批 1/0
     */
    void setApprovalPolicy(Long id, Integer keyIssue, Integer quotaIncrease);

    /**
     * 批 3b：提额生效——按字段名单列更新（MONTHLY_QUOTA/DAILY_QUOTA/BUDGET）。
     *
     * @param id 应用 id
     * @param field 目标字段名
     * @param desired 目标值（BUDGET 为金额）
     */
    void setQuota(Long id, String field, java.math.BigDecimal desired);

    // ===== 批 2 US1：团队维度 =====

    /**
     * 团队下项目数（团队删除守卫）。
     *
     * @param teamId 团队 id
     * @return 项目数
     */
    long countByTeam(long teamId);

    /**
     * 全表按团队分组项目计数（团队页批量富化）。
     *
     * @return teamId → 项目数
     */
    java.util.Map<Long, Long> countByTeamGrouped();

    /**
     * 团队集合下的启用项目（门户项目选择器，US5）。
     *
     * @param teamIds 团队 id 集合
     * @return 项目列表（仅启用）
     */
    List<App> listEnabledByTeamIds(java.util.Collection<Long> teamIds);

    /**
     * 按 id 批量查应用（门户/团队页名称拼装）。
     *
     * @param ids 应用 id 集合
     * @return 命中应用列表
     */
    List<App> findByIds(List<Long> ids);
}

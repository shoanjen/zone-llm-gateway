package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.entity.RouteTarget;

import java.util.List;

/**
 * 路由聚合仓储（gw_route + gw_route_target，含绑定引用计数）。
 */
public interface RouteRepository {

    /**
     * 路由分页：keyword 模糊匹配名称/别名/备注，id 升序。
     *
     * @param q 分页查询参数
     * @return 分页结果
     */
    PageResult<Route> page(PageQuery q);

    /**
     * 按 id 批量查路由；ids 为空时不触库、返回空列表（结果顺序不保证）。
     *
     * @param ids 路由 id 集合
     * @return 路由实体列表，无则空列表
     */
    List<Route> findByIds(List<Long> ids);

    /**
     * 路由候选目标列表（priority 升序），无则空列表。
     *
     * @param routeId 路由 id
     * @return 候选目标列表，无则空列表
     */
    List<RouteTarget> targetsOf(Long routeId);

    /**
     * 默认路由指向该路由的应用数（删除保护）。
     *
     * @param routeId 路由 id
     * @return 引用应用数
     */
    long countAppRefs(Long routeId);

    /**
     * 路由覆盖指向该路由的密钥数（删除保护）。
     *
     * @param routeId 路由 id
     * @return 引用密钥数
     */
    long countKeyRefs(Long routeId);

    /**
     * 按主键查路由，必须存在。
     *
     * @param id 路由 id
     * @return 路由实体
     * @throws com.zone.middleware.common.exception.ZoneBusinessException id 不存在时抛出（DATA_NOT_FOUND，管理面翻译为 BIZ-4004）
     */
    Route requireById(Long id);

    /**
     * 路由别名是否已存在。
     *
     * @param alias 路由别名
     * @return true=已存在
     */
    boolean existsByAlias(String alias);

    /**
     * 新增路由并回写自增 id。
     *
     * @param route 路由实体
     * @return 保存后的实体（含自增 id）
     */
    Route save(Route route);

    /**
     * 按 id 更新并返回最新实体。
     *
     * @param patch 含 id 的待更新字段
     * @return 更新后的实体
     */
    Route updateById(Route patch);

    /**
     * 全量替换路由候选（先清后插，缺省 priority/weight 补默认值；事务边界在应用层）。
     *
     * @param routeId 路由 id
     * @param targets 提交的候选列表
     * @return 替换后的候选列表（priority 升序）
     */
    List<RouteTarget> replaceTargets(Long routeId, List<RouteTarget> targets);

    /**
     * 删除路由并清空引用（应用默认/Key 覆盖置空，route-app-binding spec R4）+ 删候选。
     *
     * @param routeId 路由 id
     */
    void deleteWithUnbind(Long routeId);
}

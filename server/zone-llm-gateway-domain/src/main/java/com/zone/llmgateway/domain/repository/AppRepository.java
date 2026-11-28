package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.App;

import java.util.List;

/**
 * 应用聚合仓储（gw_app）。
 */
public interface AppRepository {

    App findById(Long id);

    /**
     * 必须存在，不存在抛 ZoneBusinessException(DATA_NOT_FOUND)，由全局异常处理器翻译为标准错误码。
     */
    App requireById(Long id);

    PageResult<App> page(PageQuery q);

    List<App> findAll();

    boolean existsByAppCode(String appCode);

    void save(App app);

    /**
     * 部分更新（null 字段不落）。
     */
    void update(App patch);

    void deleteById(Long id);

    /**
     * 设置/清除应用默认路由（routeId=null 清除）。
     */
    void setDefaultRoute(Long id, Long routeId);
}

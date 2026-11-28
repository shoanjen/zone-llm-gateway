package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.ApiKey;

import java.util.List;
import java.util.Optional;

/**
 * API 密钥聚合仓储（gw_api_key，只存哈希）。
 */
public interface ApiKeyRepository {

    Optional<ApiKey> findById(Long id);

    ApiKey requireById(Long id);

    List<ApiKey> findByApp(Long appId);

    /**
     * 该应用首个启用密钥（供代码生成占位）。
     */
    Optional<ApiKey> findFirstEnabledByApp(Long appId);

    /**
     * 密钥分页工作台：keyword 匹配名称/掩码前缀/归属人，status 过滤，签发时间倒序。
     */
    PageResult<ApiKey> pageByApp(KeyPageQuery q);

    /**
     * 应用密钥计数（分组单查询）。
     */
    java.util.Map<Long, Long> countByApp();

    void save(ApiKey apiKey);

    /**
     * 部分更新（null 字段不落）。
     */
    void update(ApiKey apiKey);

    void deleteById(Long id);

    /**
     * 设置/清除密钥路由覆盖（routeId=null 清除）。
     */
    void setRouteOverride(Long keyId, Long routeId);

    /**
     * 补录归属人：仅 owner IS NULL 的行生效（服务端强制，防 Key 借用）。
     */
    void backfillOwner(Long keyId, String owner);

    void setStatus(Long keyId, Integer status);

    /**
     * 密钥分页查询参数（入参对象化）。
     */
    record KeyPageQuery(Long appId, long page, long size, String keyword, Integer status) {
    }
}

package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.ApiKey;

import java.util.List;
import java.util.Optional;

/**
 * API 密钥聚合仓储（gw_api_key，只存哈希）。
 */
public interface ApiKeyRepository {

    /**
     * 批 3a：保存密钥公平使用限额（三列显式覆盖，null=清除=不设限）。
     *
     * @param id 密钥 id
     * @param qpmLimit 每分钟上限
     * @param concurrencyLimit 并发上限
     * @param dailyTokenQuota 每日 token 上限
     */
    void setLimits(Long id, Integer qpmLimit, Integer concurrencyLimit, Long dailyTokenQuota);

    /**
     * 批 3a：按 id 集合取密钥（夜间重算 owner 回填；空集合返回空列表）。
     *
     * @param ids 密钥 id 集合
     * @return 密钥列表（缺失 id 不出现在结果中）
     */
    List<ApiKey> findByIds(java.util.Collection<Long> ids);

    /**
     * 按主键查密钥；不存在返回 empty。
     *
     * @param id 密钥 id
     * @return 密钥实体，不存在为 empty
     */
    Optional<ApiKey> findById(Long id);

    /**
     * 按主键查密钥，必须存在。
     *
     * @param id 密钥 id
     * @return 密钥实体
     * @throws com.zone.middleware.common.exception.ZoneBusinessException id 不存在时抛出（DATA_NOT_FOUND，管理面翻译为 BIZ-4004）
     */
    ApiKey requireById(Long id);

    /**
     * 查应用下全部密钥（含禁用），无则空列表。
     *
     * @param appId 应用 id
     * @return 密钥列表，无则空列表
     */
    List<ApiKey> findByApp(Long appId);

    /**
     * 该应用首个启用密钥（供代码生成占位）。
     *
     * @param appId 应用 id
     * @return 首个启用状态密钥，无则 empty
     */
    Optional<ApiKey> findFirstEnabledByApp(Long appId);

    /**
     * 密钥分页工作台：keyword 匹配名称/掩码前缀/归属人，status 过滤，签发时间倒序。
     *
     * @param q 分页查询参数
     * @return 分页结果
     */
    PageResult<ApiKey> pageByApp(KeyPageQuery q);

    /**
     * 应用密钥计数（分组单查询）。
     *
     * @return appId → 密钥数
     */
    java.util.Map<Long, Long> countByApp();

    /**
     * 新增密钥并回写自增 id。
     *
     * @param apiKey 密钥实体
     */
    void save(ApiKey apiKey);

    /**
     * 部分更新（null 字段不落）。
     *
     * @param apiKey 含 id 的待更新字段
     */
    void update(ApiKey apiKey);

    /**
     * 按 id 删除密钥。
     *
     * @param id 密钥 id
     */
    void deleteById(Long id);

    /**
     * 设置/清除密钥路由覆盖（routeId=null 清除）。
     *
     * @param keyId 密钥 id
     * @param routeId 路由 id，null 清除
     */
    void setRouteOverride(Long keyId, Long routeId);

    /**
     * 补录归属人：仅 owner IS NULL 的行生效（服务端强制，防 Key 借用）。
     *
     * @param keyId 密钥 id
     * @param owner 归属人
     */
    void backfillOwner(Long keyId, String owner);

    /**
     * 更新密钥状态（1 启用 0 禁用）。
     *
     * @param keyId 密钥 id
     * @param status 目标状态：1 启用 0 禁用
     */
    void setStatus(Long keyId, Integer status);

    /**
     * 密钥分页查询参数（入参对象化）。
     */
    record KeyPageQuery(Long appId, long page, long size, String keyword, Integer status) {
    }

    // ===== 批 2 US2：成员归属 =====

    /**
     * 停用某成员名下全部密钥（停用成员级联，FR-008）。
     *
     * @param memberId 成员 id
     */
    void disableAllOfMember(long memberId);

    /**
     * 密钥移交：from 名下全部密钥归属改为 to（历史用量不动）。
     *
     * @param fromMemberId 移交方成员 id
     * @param toMemberId   接收方成员 id
     * @return 移交密钥数
     */
    int transferOwnership(long fromMemberId, long toMemberId);

    /**
     * 按归属成员分组密钥计数（名册页富化）。
     *
     * @return memberId → 密钥数
     */
    java.util.Map<Long, Long> countByOwnerGrouped();

    /**
     * 移交单把密钥归属到成员（owner 文本保留，展示优先成员名；FR-009/FR-003）。
     *
     * @param keyId   密钥 id
     * @param memberId 目标成员 id
     */
    void updateOwnerMember(long keyId, long memberId);

    /**
     * 门户可见密钥分页：本人归属 或 本人所属团队项目下的密钥（US5 FR-023/FR-024）。
     */
    record PortalQuery(long memberId, java.util.Collection<Long> teamIds, long page, long size, String keyword) {
    }

    /**
     * 按门户可见性分页查询。
     *
     * @param q 门户查询
     * @return 分页结果
     */
    PageResult<ApiKey> pageForPortal(PortalQuery q);

    /**
     * 某成员名下密钥数（离职停用报告计数）。
     *
     * @param memberId 成员 id
     * @return 密钥数
     */
    long countByOwner(long memberId);
}

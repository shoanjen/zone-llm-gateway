package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.IdentitySource;

import java.util.List;

/**
 * 身份源配置仓储（type 唯一；凭据加解密在实现内完成，接口面只出实体）。
 */
public interface IdentitySourceRepository {

    /**
     * 按类型查身份源；不存在返回 null。
     *
     * @param type FEISHU/WECOM/DINGTALK
     * @return 身份源或 null
     */
    IdentitySource findByType(String type);

    /**
     * 全部身份源配置。
     *
     * @return 身份源列表
     */
    List<IdentitySource> findAll();

    /**
     * 保存身份源（存在按 type 更新、不存在插入并回写 id）。
     *
     * @param source 身份源实体（凭据密文已就绪）
     */
    void save(IdentitySource source);

    /**
     * 更新最近同步时间（同步完成回写）。
     *
     * @param type 身份源类型
     * @param at   时间
     */
    void updateLastSyncAt(String type, java.time.LocalDateTime at);
}

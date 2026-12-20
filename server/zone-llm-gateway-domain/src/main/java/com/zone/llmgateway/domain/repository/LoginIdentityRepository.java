package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.LoginIdentity;

import java.util.List;

/**
 * 登录身份仓储（账号合并与解绑的操作对象；(source, external_id) 唯一）。
 */
public interface LoginIdentityRepository {

    /**
     * 按外部身份定位登录身份；不存在返回 null。
     *
     * @param source     来源常量（外部源）
     * @param externalId 外部用户稳定 id
     * @return 登录身份或 null
     */
    LoginIdentity findByExternal(String source, String externalId);

    /**
     * 某成员的全部登录身份。
     *
     * @param memberId 成员 id
     * @return 登录身份列表
     */
    List<LoginIdentity> listByMember(long memberId);

    /**
     * 某来源的全部登录身份（离职比对基准）。
     *
     * @param source 来源常量
     * @return 登录身份列表
     */
    List<LoginIdentity> listBySource(String source);

    /**
     * 新增登录身份并回写自增 id。
     *
     * @param identity 登录身份实体
     */
    void save(LoginIdentity identity);

    /**
     * 删除登录身份（解绑）。
     *
     * @param id 登录身份 id
     */
    void deleteById(long id);
}

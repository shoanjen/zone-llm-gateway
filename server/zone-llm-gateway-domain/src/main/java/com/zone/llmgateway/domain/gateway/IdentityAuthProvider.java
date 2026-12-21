package com.zone.llmgateway.domain.gateway;

import java.util.List;

/**
 * 外部身份源适配 SPI（research D1/D8）：三家开放平台直连 REST，差异收敛在 infra 适配器内，
 * service 只面向本接口（认证换人 + 通讯录拉取 + 连通性探测）。适配器以 {@link #source()} 标识。
 */
public interface IdentityAuthProvider {

    /** 来源常量（FEISHU/WECOM/DINGTALK，与 Member.SOURCE_* 同值）。 */
    String source();

    /** 连通性/凭据探测（配置保存与「测试连接」）。 */
    void ping();

    /** OAuth 授权码换登录身份（前端中转的 code，research D2）。 */
    ExternalIdentity exchangeIdentity(String code, String redirectUri);

    /** 通讯录部门全量（分页在适配器内收敛）。 */
    List<DirectoryDept> listDepartments();

    /** 指定部门成员全量（deptExternalId=null 时常表示根/全量语义，由适配器定义）。 */
    List<DirectoryUser> listUsers(String deptExternalId);

    /**
     * 拼装授权页 URL（research D2：登录页按钮跳转，redirect_uri 为前端 /login/callback）。
     * 缺省无授权页（适配器未提供时登录页不渲染该源按钮）。
     *
     * @param state OAuth 防伪 state（一次性随机串）
     * @return 授权页 URL，或 null 表示未配置
     */
    default String authorizeUrl(String state) {
        return null;
    }

    /** 外部登录身份（合并识别键 phone/email；union_id 仅冗余）。 */
    record ExternalIdentity(String externalId, String unionId, String phone, String email, String displayName) {
    }

    /** 外部部门（external_id 为部门稳定标识，映射 gw_team.external_id）。 */
    record DirectoryDept(String externalId, String name, String parentExternalId) {
    }

    /** 外部成员（deptExternalIds 一人多部门语义）。 */
    record DirectoryUser(String externalId, String unionId, String phone, String email,
                         String displayName, List<String> deptExternalIds) {
    }
}

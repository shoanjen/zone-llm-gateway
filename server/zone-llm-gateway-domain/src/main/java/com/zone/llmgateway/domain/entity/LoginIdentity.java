package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 登录身份（成员在某外部身份源下的外部标识；一人可多条，账号合并/解绑的操作对象）。
 * (source, external_id) 唯一；union_id 仅冗余展示不作合并键。
 */
@Data
public class LoginIdentity {

    private Long id;

    private Long memberId;
    private String source;
    private String externalId;
    private String externalUnionId;
    private String displayName;
    private LocalDateTime createdAt;

    /**
     * 校验来源受支持：登录身份只挂外部源（本地凭据在 gw_member.password_hash）。
     *
     * @param source 来源常量
     * @throws IllegalStateException 来源为空/LOCAL（不受支持）
     */
    public static void assertSourceSupported(String source) {
        if (source == null || source.isBlank() || Member.SOURCE_LOCAL.equals(source)) {
            throw new IllegalStateException("登录身份仅支持外部身份源: " + source);
        }
    }
}

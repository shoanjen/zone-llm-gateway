package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 成员（组织内自然人档案；只停用不物理删除，历史用量与操作归属始终可追溯）。
 * 字段与约束见 V3 迁移 gw_member；全局角色与来源为固定枚举常量。
 */
@Data
public class Member {

    /** 全局角色：平台管理员（全局管理）。 */
    public static final String ROLE_PLATFORM_ADMIN = "PLATFORM_ADMIN";
    /** 全局角色：普通成员（自助）。 */
    public static final String ROLE_MEMBER = "MEMBER";
    /** 全局角色：只读（财务/审计查看）。 */
    public static final String ROLE_READ_ONLY = "READ_ONLY";

    /** 来源：本地账号（恒可用保底）。 */
    public static final String SOURCE_LOCAL = "LOCAL";
    /** 来源：飞书。 */
    public static final String SOURCE_FEISHU = "FEISHU";
    /** 来源：企微。 */
    public static final String SOURCE_WECOM = "WECOM";
    /** 来源：钉钉。 */
    public static final String SOURCE_DINGTALK = "DINGTALK";
    /** 来源：通讯录同步新建。 */
    public static final String SOURCE_SYNC = "SYNC";

    private Long id;

    private String username;
    private String name;
    /** 账号合并识别键（唯一；NULL 不参与冲突）。 */
    private String phone;
    private String email;
    /** bcrypt；仅 LOCAL 来源有值（外部成员可后续设置）。 */
    private String passwordHash;
    private String globalRole;
    /** 1启用 0停用 */
    private Integer status;
    private String source;
    private LocalDateTime lastLoginAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // ===== 业务规则 =====

    public boolean isActive() {
        return status != null && status == 1;
    }

    public void disable() {
        this.status = 0;
    }

    public void enable() {
        this.status = 1;
    }

    public void recordLogin(LocalDateTime at) {
        this.lastLoginAt = at;
    }

    /**
     * 外部来源成员的登录账号生成：小写来源前缀 + 外部 id（gw_member.username 列宽 64）。
     *
     * @param source     来源常量（FEISHU/WECOM/DINGTALK）
     * @param externalId 外部用户稳定 id
     * @return 生成的登录账号
     * @throws IllegalStateException 拼接结果超过 64 字符（违反列约束，属配置/数据异常）
     */
    public static String externalUsername(String source, String externalId) {
        String username = source.toLowerCase() + "_" + externalId;
        if (username.length() > 64) {
            throw new IllegalStateException("外部登录账号超过 64 字符: " + source);
        }
        return username;
    }
}

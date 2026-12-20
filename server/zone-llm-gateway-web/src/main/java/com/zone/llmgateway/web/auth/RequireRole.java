package com.zone.llmgateway.web.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * RBAC 角色要求（批 2 US3）：类级/方法级标注（方法优先），签名链 requireLogin 之后执行。
 * 值取本注解常量（PLATFORM_ADMIN/MEMBER/READ_ONLY/TEAM_ADMIN）；
 * TEAM_ADMIN 判定 = 全局 MEMBER + 任一团队 TEAM_ADMIN 归属（管辖集合随 ActorContext 下发）。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireRole {

    /** 平台管理员。 */
    String PLATFORM_ADMIN = "PLATFORM_ADMIN";
    /** 普通成员（全局）。 */
    String MEMBER = "MEMBER";
    /** 只读（财务/审计）。 */
    String READ_ONLY = "READ_ONLY";
    /** 团队管理员（团队内）。 */
    String TEAM_ADMIN = "TEAM_ADMIN";

    String[] value();
}

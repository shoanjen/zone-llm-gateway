package com.zone.llmgateway.domain.valueobject;

import java.util.List;

/**
 * 操作者上下文（不可变值对象）：RBAC 拦截器按会话+名册解析后随请求暂存，
 * service 层团队范围校验（assertTeamScope）据此裁决。
 */
public record ActorContext(
        long memberId,
        String username,
        /** 全局角色快照（会话缺省时回填自名册） */
        String globalRole,
        /** 管辖团队 id 集合（团队管理员归属；其余角色为空列表） */
        List<Long> managedTeamIds) {

    public boolean isPlatformAdmin() {
        return MemberRoles.PLATFORM_ADMIN.equals(globalRole);
    }

    /** 团队管理员语义：全局普通成员 + 任一团队 TEAM_ADMIN 归属。 */
    public boolean isTeamAdmin() {
        return MemberRoles.MEMBER.equals(globalRole) && managedTeamIds != null && !managedTeamIds.isEmpty();
    }

    /** 团队范围谓词：平台管理员恒真；团队管理员限管辖团队；其余为假（抛错归 service 边界——domain 框架纯净）。 */
    public boolean inScope(Long teamId) {
        if (isPlatformAdmin()) {
            return true;
        }
        return teamId != null && isTeamAdmin() && managedTeamIds.contains(teamId);
    }

    /** 角色常量（引用 Member 的规范值，独立成类避免值对象循环依赖语义）。 */
    public static final class MemberRoles {
        public static final String PLATFORM_ADMIN = "PLATFORM_ADMIN";
        public static final String MEMBER = "MEMBER";
        public static final String READ_ONLY = "READ_ONLY";
        public static final String TEAM_ADMIN = "TEAM_ADMIN";

        private MemberRoles() {
        }
    }
}

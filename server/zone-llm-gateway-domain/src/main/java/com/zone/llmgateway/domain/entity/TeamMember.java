package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 成员-团队关系（一人多团队；团队管理员角色落关系上，全局角色在 Member）。
 */
@Data
public class TeamMember {

    /** 团队内角色：团队管理员（限本团队管理）。 */
    public static final String ROLE_TEAM_ADMIN = "TEAM_ADMIN";
    /** 团队内角色：普通成员。 */
    public static final String ROLE_MEMBER = "MEMBER";

    private Long id;

    private Long teamId;
    private Long memberId;
    private String teamRole;
    private LocalDateTime createdAt;
}

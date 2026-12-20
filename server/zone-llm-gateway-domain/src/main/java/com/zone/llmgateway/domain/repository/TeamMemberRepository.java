package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.TeamMember;

import java.util.List;

/**
 * 成员-团队关系仓储。
 */
public interface TeamMemberRepository {

    /**
     * 某成员的全部团队关系（一人多团队）。
     *
     * @param memberId 成员 id
     * @return 关系列表
     */
    List<TeamMember> listByMember(long memberId);

    /**
     * 全量成员-团队关系（名册页归属映射；组织规模内全表读可接受）。
     *
     * @return 关系列表
     */
    List<TeamMember> listAll();

    /**
     * 某团队的全部成员关系。
     *
     * @param teamId 团队 id
     * @return 关系列表
     */
    List<TeamMember> listByTeam(long teamId);

    /**
     * 团队成员数（团队删除守卫/统计）。
     *
     * @param teamId 团队 id
     * @return 成员数
     */
    long countByTeam(long teamId);

    /**
     * 全表按团队分组成员计数（页内批量富化，免逐行查询）。
     *
     * @return teamId → 成员数
     */
    java.util.Map<Long, Long> countByTeamGrouped();

    /**
     * 全量重设某成员的团队归属（先删后插，调用方保证非空语义）。
     *
     * @param memberId       成员 id
     * @param memberships    目标关系集合
     */
    void replaceForMember(long memberId, List<TeamMember> memberships);

    /**
     * 设置单条关系角色（存在则更新，不存在则插入）。
     *
     * @param membership 关系（teamId/memberId/teamRole）
     */
    void save(TeamMember membership);
}

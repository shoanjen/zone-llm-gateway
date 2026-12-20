package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.request.AdminInitCmd;
import com.zone.llmgateway.service.service.FirstAdminAppService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

/**
 * 首管理员初始化用例实现（批 2 成员模型）：零成员判定 → 密码配置检查 → 入参定界 →
 * 确保默认团队 → BCrypt 建 PLATFORM_ADMIN 成员 → 并入默认团队；
 * 多实例并发首启撞成员账号唯一键按已创建处理（幂等）。交互部署走初始化向导（SetupAppService），
 * 本引导面向静默部署（容器/CI 环境变量），两者同受零成员守卫保护。
 */
@Service
@RequiredArgsConstructor
public class FirstAdminAppServiceImpl implements FirstAdminAppService {

    /** 本地账号用户名列宽约束（gw_member.username 列 64，本地引导沿用 ≤32 静默部署惯例）。 */
    private static final int USERNAME_MAX = 32;
    /** BCrypt 有效口令下界（字节）。 */
    private static final int PASSWORD_MIN_BYTES = 8;
    /** BCrypt 只取前 72 字节，超长拒绝而非静默截断。 */
    private static final int PASSWORD_MAX_BYTES = 72;
    /** 默认团队编码（V3 迁移种子同值）。 */
    private static final String DEFAULT_TEAM_CODE = "default";

    private final MemberRepository memberRepository;
    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Override
    public boolean ensureFirstAdmin(AdminInitCmd cmd) {
        return guard("ensureFirstAdmin", () -> doEnsureFirstAdmin(cmd));
    }

    private boolean doEnsureFirstAdmin(AdminInitCmd cmd) {
        if (memberRepository.count() > 0) {
            return false;
        }
        String username = cmd.username() == null ? "" : cmd.username().trim();
        String password = cmd.password();
        if (password == null || password.isBlank()) {
            ZoneLog.warn("FirstAdminAppService", "ensureFirstAdmin",
                    "成员表为空且未配置初始密码（环境变量 LLM_GW_ADMIN_PASSWORD），跳过创建（交互部署请走初始化向导）");
            return false;
        }
        if (username.isEmpty()) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "管理员用户名必填");
        }
        if (username.length() > USERNAME_MAX) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "管理员用户名超长（最长 32 字符）");
        }
        int passwordBytes = password.getBytes(StandardCharsets.UTF_8).length;
        if (passwordBytes < PASSWORD_MIN_BYTES || passwordBytes > PASSWORD_MAX_BYTES) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "初始密码长度需在 8–72 字节之间");
        }
        Team defaultTeam = ensureDefaultTeam();
        Member member = new Member();
        member.setUsername(username);
        member.setName(username);
        member.setPasswordHash(encoder.encode(password));
        member.setGlobalRole(Member.ROLE_PLATFORM_ADMIN);
        member.setStatus(1);
        member.setSource(Member.SOURCE_LOCAL);
        try {
            memberRepository.save(member);
        } catch (DuplicateKeyException e) {
            // 多实例并发首启：成员账号唯一键保证只建出一个，按已创建处理
            return false;
        }
        TeamMember membership = new TeamMember();
        membership.setTeamId(defaultTeam.getId());
        membership.setMemberId(member.getId());
        membership.setTeamRole(TeamMember.ROLE_MEMBER);
        teamMemberRepository.save(membership);
        ZoneLog.info("FirstAdminAppService", "ensureFirstAdmin", "首管理员已创建为平台管理员成员: {}", username);
        return true;
    }

    /** 确保默认团队存在（V3 已种子，此处兜底全新未迁移场景），返回默认团队。 */
    private Team ensureDefaultTeam() {
        Team team = teamRepository.findByCode(DEFAULT_TEAM_CODE);
        if (team != null) {
            return team;
        }
        team = new Team();
        team.setCode(DEFAULT_TEAM_CODE);
        team.setName("默认团队");
        team.setStatus(1);
        team.setSource(Team.SOURCE_LOCAL);
        teamRepository.save(team);
        return team;
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e.getMessage());
            throw e;
        }
    }
}

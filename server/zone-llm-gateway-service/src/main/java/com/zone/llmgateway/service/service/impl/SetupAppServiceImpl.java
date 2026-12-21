package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.gateway.SessionTokenGateway;
import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.domain.repository.IdentitySourceRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.request.IdentitySourceSaveReq;
import com.zone.llmgateway.service.request.SetupAdminReq;
import com.zone.llmgateway.service.request.SetupIdentitySourceReq;
import com.zone.llmgateway.service.response.IdentitySourceRes;
import com.zone.llmgateway.service.response.LoginRes;
import com.zone.llmgateway.service.response.SetupStatusRes;
import com.zone.llmgateway.service.service.IdentitySourceAdminService;
import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.service.service.SetupAppService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Supplier;

/**
 * 初始化向导用例实现（US4）：零成员守卫（BIZ-7007）→ 建平台管理员成员（BCrypt）→
 * 确保默认团队 → 并入团队 → 签发会话（即登录态）；第二步复用 IdentitySourceAdminService.save。
 * 与 FirstAdminAppService（环境变量静默部署）互斥于同一零成员窗口，两者幂等可并存。
 */
@Service
public class SetupAppServiceImpl implements SetupAppService {

    private static final String DEFAULT_TEAM_CODE = "default";

    private final MemberRepository memberRepository;
    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final SessionTokenGateway sessionTokenGateway;
    private final IdentitySourceAdminService identitySourceAdminService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public SetupAppServiceImpl(MemberRepository memberRepository,
                               TeamRepository teamRepository,
                               TeamMemberRepository teamMemberRepository,
                               SessionTokenGateway sessionTokenGateway,
                               IdentitySourceAdminService identitySourceAdminService) {
        this.memberRepository = memberRepository;
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.sessionTokenGateway = sessionTokenGateway;
        this.identitySourceAdminService = identitySourceAdminService;
    }

    @Override
    public SetupStatusRes status() {
        return guard("status", () -> {
            List<String> enabled = memberRepository.count() > 0 ? identitySourceAdminService.enabledTypes() : List.of();
            return new SetupStatusRes(memberRepository.count() > 0, enabled);
        });
    }

    @Override
    public LoginRes admin(SetupAdminReq req) {
        return guard("admin", () -> {
            assertWindowOpen();
            String username = req.getUsername() == null ? "" : req.getUsername().trim();
            String name = req.getName() == null || req.getName().isBlank() ? username : req.getName().trim();
            if (username.isEmpty()) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "登录账号必填");
            }
            int bytes = req.getPassword() == null ? 0 : req.getPassword().getBytes(StandardCharsets.UTF_8).length;
            if (bytes < 8 || bytes > 72) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "初始密码长度需在 8–72 字节之间");
            }
            Team defaultTeam = ensureDefaultTeam();
            Member member = new Member();
            member.setUsername(username);
            member.setName(name);
            member.setPasswordHash(encoder.encode(req.getPassword()));
            member.setGlobalRole(Member.ROLE_PLATFORM_ADMIN);
            member.setStatus(1);
            member.setSource(Member.SOURCE_LOCAL);
            memberRepository.save(member);
            TeamMember membership = new TeamMember();
            membership.setTeamId(defaultTeam.getId());
            membership.setMemberId(member.getId());
            membership.setTeamRole(TeamMember.ROLE_MEMBER);
            teamMemberRepository.save(membership);
            String token = sessionTokenGateway.issue(String.valueOf(member.getId()), username, member.getGlobalRole());
            ZoneLog.info("SetupAppService", "admin", "初始化向导已创建超级管理员: {}", username);
            return new LoginRes(token, username);
        });
    }

    @Override
    public IdentitySourceRes identitySource(SetupIdentitySourceReq req, AdminSession operator) {
        return guard("identitySource", () -> {
            assertIdentitySourceWindow(operator);
            IdentitySourceSaveReq save = new IdentitySourceSaveReq();
            save.setType(req.getType());
            save.setCredential(req.getCredential());
            save.setRedirectUri(req.getRedirectUri());
            save.setEnabled(true);
            save.setSkipTest(req.getSkipTest());
            return identitySourceAdminService.save(save);
        });
    }

    private void assertWindowOpen() {
        if (memberRepository.count() > 0) {
            throw new ZoneBusinessException(GatewayBizError.SETUP_NOT_AVAILABLE, "系统已初始化，设置向导不可用");
        }
    }

    /** 第二步窗口：零成员，或调用者为启用中的平台管理员（第一步 token 天然携带——向导两步流语义）。 */
    private void assertIdentitySourceWindow(AdminSession operator) {
        if (memberRepository.count() == 0) {
            return;
        }
        boolean platformAdminSession = operator != null
                && operator.userId() != null
                && Member.ROLE_PLATFORM_ADMIN.equals(operator.globalRole());
        if (!platformAdminSession) {
            throw new ZoneBusinessException(GatewayBizError.SETUP_NOT_AVAILABLE, "系统已初始化，设置向导不可用");
        }
    }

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

    /** 未预期异常兜底：定码异常透传，其余留痕重抛。 */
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

package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.LoginIdentity;
import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.gateway.SessionTokenGateway;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.LoginIdentityRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.request.ChangePasswordReq;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.service.request.MemberPageReq;
import com.zone.llmgateway.service.request.MemberStatusReq;
import com.zone.llmgateway.service.request.MemberTeamsReq;
import com.zone.llmgateway.service.request.MemberUpsertReq;
import com.zone.llmgateway.service.request.ResetPasswordReq;
import com.zone.llmgateway.service.request.TransferKeysReq;
import com.zone.llmgateway.service.response.ChangePasswordRes;
import com.zone.llmgateway.service.response.MemberDetailRes;
import com.zone.llmgateway.service.response.MemberRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.ResetPasswordRes;
import com.zone.llmgateway.service.response.TransferKeysRes;
import com.zone.llmgateway.service.service.MemberAdminService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.common.util.ZoneRandomUtils;
import com.zone.middleware.log.ZoneLog;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 成员名册用例实现（US2）：唯一键约束、最后平台管理员守卫（BIZ-7005）、
 * 停用级联（密钥全停+会话吊销）、启用不恢复密钥、移交保留历史、重置/改密吊销会话、
 * 登录身份绑定解绑。成员只停用不物理删除（FR-011）。
 */
@Service
public class MemberAdminServiceImpl implements MemberAdminService {

    /** 本地账号用户名长度上限（gw_member.username 列 64；本地创建沿用 ≤32 静默部署惯例，外部生成账号可达 64）。 */
    private static final int USERNAME_MAX = 32;
    /** BCrypt 有效口令下界（字节）。 */
    private static final int PASSWORD_MIN_BYTES = 8;
    /** BCrypt 只取前 72 字节，超长拒绝而非静默截断。 */
    private static final int PASSWORD_MAX_BYTES = 72;
    /** 合法全局角色。 */
    private static final Set<String> ROLES = Set.of(Member.ROLE_PLATFORM_ADMIN, Member.ROLE_MEMBER, Member.ROLE_READ_ONLY);

    private final MemberRepository memberRepository;
    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final ApiKeyRepository apiKeyRepository;
    private final LoginIdentityRepository loginIdentityRepository;
    private final SessionTokenGateway sessionTokenGateway;
    private final com.zone.llmgateway.domain.repository.UsageStatRepository usageStatRepository;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public MemberAdminServiceImpl(MemberRepository memberRepository,
                                  TeamRepository teamRepository,
                                  TeamMemberRepository teamMemberRepository,
                                  ApiKeyRepository apiKeyRepository,
                                  LoginIdentityRepository loginIdentityRepository,
                                  SessionTokenGateway sessionTokenGateway,
                                  com.zone.llmgateway.domain.repository.UsageStatRepository usageStatRepository) {
        this.memberRepository = memberRepository;
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.apiKeyRepository = apiKeyRepository;
        this.loginIdentityRepository = loginIdentityRepository;
        this.sessionTokenGateway = sessionTokenGateway;
        this.usageStatRepository = usageStatRepository;
    }

    @Override
    public PageRes<MemberRes> page(MemberPageReq req) {
        return guard("page", () -> {
            PageResult<Member> result = memberRepository.page(
                    new PageQuery(req.getPage(), req.getSize(), req.getKeyword()));
            Map<Long, String> teamNames = teamNameMap();
            Map<Long, List<TeamMember>> membershipsByMember = new HashMap<>();
            for (TeamMember tm : teamMemberRepository.listAll()) {
                membershipsByMember.computeIfAbsent(tm.getMemberId(), k -> new ArrayList<>()).add(tm);
            }
            Map<Long, Long> keyCounts = apiKeyRepository.countByOwnerGrouped();
            List<MemberRes> records = new ArrayList<>();
            for (Member m : result.records()) {
                if (req.getStatus() != null && m.getStatus() != null && !req.getStatus().equals(m.getStatus())) {
                    continue;
                }
                records.add(toRes(m, membershipsByMember.getOrDefault(m.getId(), List.of()), teamNames,
                        keyCounts.getOrDefault(m.getId(), 0L)));
            }
            return new PageRes<>(records, result.total());
        });
    }

    @Override
    public MemberDetailRes detail(IdReq req) {
        return guard("detail", () -> {
            Member member = requireMember(req.getId());
            Map<Long, String> teamNames = teamNameMap();
            MemberRes res = toRes(member, teamMemberRepository.listByMember(member.getId()), teamNames,
                    apiKeyRepository.countByOwnerGrouped().getOrDefault(member.getId(), 0L));
            List<MemberDetailRes.IdentityRef> identities = loginIdentityRepository.listByMember(member.getId())
                    .stream().map(i -> new MemberDetailRes.IdentityRef(i.getId(), i.getSource(), i.getExternalId(), i.getDisplayName()))
                    .toList();
            // 批 3a US4：本月用量汇总 + 名下密钥明细（日账归属快照口径）
            java.time.LocalDate monthStart = java.time.LocalDate.now().withDayOfMonth(1);
            var rows = usageStatRepository.listByOwner(member.getId(), monthStart, java.time.LocalDate.now());
            var grouped = rows.stream().collect(java.util.stream.Collectors.groupingBy(
                    r -> r.getKeyId() == null ? 0L : r.getKeyId()));
            var summary = new com.zone.llmgateway.service.response.MemberUsageRowRes(member.getId(), member.getName(),
                    rows.stream().mapToLong(r -> r.getRequestCount() == null ? 0 : r.getRequestCount()).sum(),
                    rows.stream().mapToLong(r -> r.getSuccessCount() == null ? 0 : r.getSuccessCount()).sum(),
                    rows.stream().mapToLong(r -> r.getTotalTokens() == null ? 0 : r.getTotalTokens()).sum(),
                    rows.stream().map(r -> r.getCost() == null ? java.math.BigDecimal.ZERO : r.getCost())
                            .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add),
                    null);
            var owned = apiKeyRepository.pageForPortal(
                    new ApiKeyRepository.PortalQuery(member.getId(), List.of(), 1, 200, null)).records();
            java.time.LocalDate today = java.time.LocalDate.now();
            List<com.zone.llmgateway.service.response.KeyUsageRowRes> keyRows = new ArrayList<>();
            for (ApiKey k : owned) {
                var g = grouped.getOrDefault(k.getId(), List.of());
                keyRows.add(new com.zone.llmgateway.service.response.KeyUsageRowRes(k.getId(), k.getName(),
                        com.zone.llmgateway.common.util.ApiKeyManager.displayOf(k.getKeyPrefix()),
                        member.getId(), member.getName(), k.getAppId(), null,
                        g.stream().mapToLong(r -> r.getRequestCount() == null ? 0 : r.getRequestCount()).sum(),
                        g.stream().mapToLong(r -> r.getSuccessCount() == null ? 0 : r.getSuccessCount()).sum(),
                        g.stream().mapToLong(r -> r.getTotalTokens() == null ? 0 : r.getTotalTokens()).sum(),
                        g.stream().map(r -> r.getCost() == null ? java.math.BigDecimal.ZERO : r.getCost())
                                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add),
                        k.getQpmLimit(), k.getConcurrencyLimit(), k.getDailyTokenQuota(),
                        g.stream().filter(r -> today.equals(r.getStatDate()))
                                .mapToLong(r -> r.getTotalTokens() == null ? 0 : r.getTotalTokens()).sum(),
                        k.getStatus()));
            }
            return new MemberDetailRes(res, identities, summary, keyRows);
        });
    }

    @Override
    public MemberRes create(MemberUpsertReq req) {
        return guard("create", () -> {
            String username = blankToEmpty(req.getUsername());
            String name = blankToEmpty(req.getName());
            if (username.isEmpty()) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "登录账号必填");
            }
            if (username.length() > USERNAME_MAX) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "登录账号最长 32 字符");
            }
            if (name.isEmpty()) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "姓名必填");
            }
            assertPasswordValid(req.getPassword());
            if (memberRepository.findByUsername(username) != null) {
                throw new ZoneBusinessException(BusinessError.DATA_CONFLICT, "登录账号已存在: " + username);
            }
            assertPhoneEmailFree(req.getPhone(), req.getEmail(), null);
            Member member = new Member();
            member.setUsername(username);
            member.setName(name);
            member.setPhone(blankToNull(req.getPhone()));
            member.setEmail(blankToNull(req.getEmail()));
            member.setPasswordHash(encoder.encode(req.getPassword()));
            member.setGlobalRole(validateRole(req.getGlobalRole(), Member.ROLE_MEMBER));
            member.setStatus(1);
            member.setSource(Member.SOURCE_LOCAL);
            try {
                memberRepository.save(member);
            } catch (DuplicateKeyException e) {
                throw new ZoneBusinessException(BusinessError.DATA_CONFLICT, "账号/手机号/邮箱与既有成员冲突");
            }
            return toRes(member, List.of(), Map.of(), 0L);
        });
    }

    @Override
    public MemberRes update(MemberUpsertReq req) {
        return guard("update", () -> {
            Member old = requireMember(req.getId());
            if (req.getGlobalRole() != null) {
                String newRole = validateRole(req.getGlobalRole(), null);
                boolean demoting = Member.ROLE_PLATFORM_ADMIN.equals(old.getGlobalRole())
                        && !Member.ROLE_PLATFORM_ADMIN.equals(newRole);
                if (demoting && old.isActive() && memberRepository.countEnabledPlatformAdmins() <= 1) {
                    throw new ZoneBusinessException(GatewayBizError.LAST_PLATFORM_ADMIN,
                            "最后一个平台管理员不可降级");
                }
            }
            assertPhoneEmailFree(req.getPhone(), req.getEmail(), old.getId());
            Member patch = new Member();
            patch.setId(old.getId());
            patch.setName(req.getName());
            patch.setPhone(req.getPhone());
            patch.setEmail(req.getEmail());
            patch.setGlobalRole(req.getGlobalRole());
            patch.setUsername(null); // 账号不可改
            try {
                memberRepository.update(patch);
            } catch (DuplicateKeyException e) {
                throw new ZoneBusinessException(BusinessError.DATA_CONFLICT, "手机号/邮箱与既有成员冲突");
            }
            return toRes(memberRepository.findById(old.getId()),
                    teamMemberRepository.listByMember(old.getId()), teamNameMap(),
                    apiKeyRepository.countByOwnerGrouped().getOrDefault(old.getId(), 0L));
        });
    }

    @Override
    public MemberRes status(MemberStatusReq req) {
        return guard("status", () -> {
            Member member = requireMember(req.getId());
            if (req.getStatus() != null && req.getStatus() == 0) {
                boolean disablingLastAdmin = Member.ROLE_PLATFORM_ADMIN.equals(member.getGlobalRole())
                        && member.isActive()
                        && memberRepository.countEnabledPlatformAdmins() <= 1;
                if (disablingLastAdmin) {
                    throw new ZoneBusinessException(GatewayBizError.LAST_PLATFORM_ADMIN,
                            "最后一个平台管理员不可停用");
                }
                member.disable();
                memberRepository.update(member);
                // 级联：名下密钥全停 + 会话吊销（FR-008，秒级 SC-003）
                apiKeyRepository.disableAllOfMember(member.getId());
                sessionTokenGateway.revokeAllForUser(String.valueOf(member.getId()));
            } else {
                member.enable();
                memberRepository.update(member);
                // 启用不自动恢复密钥（FR-008），由管理员逐把决定
            }
            return toRes(memberRepository.findById(member.getId()),
                    teamMemberRepository.listByMember(member.getId()), teamNameMap(),
                    apiKeyRepository.countByOwnerGrouped().getOrDefault(member.getId(), 0L));
        });
    }

    @Override
    public MemberRes teams(MemberTeamsReq req) {
        return guard("teams", () -> {
            Member member = requireMember(req.getId());
            List<TeamMember> memberships = new ArrayList<>();
            if (req.getMemberships() != null) {
                for (MemberTeamsReq.Membership m : req.getMemberships()) {
                    Team team = teamRepository.findById(m.teamId());
                    if (team == null) {
                        throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "团队不存在: " + m.teamId());
                    }
                    TeamMember tm = new TeamMember();
                    tm.setTeamId(team.getId());
                    tm.setMemberId(member.getId());
                    tm.setTeamRole(m.teamRole());
                    memberships.add(tm);
                }
            }
            for (TeamMember tm : memberships) {
                assertScope(tm.getTeamId());
            }
            teamMemberRepository.replaceForMember(member.getId(), memberships);
            return toRes(memberRepository.findById(member.getId()), memberships, teamNameMap(),
                    apiKeyRepository.countByOwnerGrouped().getOrDefault(member.getId(), 0L));
        });
    }

    @Override
    public TransferKeysRes transferKeys(TransferKeysReq req) {
        return guard("transferKeys", () -> {
            requireMember(req.getFromMemberId());
            Member to = requireMember(req.getToMemberId());
            if (!to.isActive()) {
                throw new ZoneBusinessException(BusinessError.DATA_CONFLICT, "接收成员已停用: " + to.getUsername());
            }
            int transferred = apiKeyRepository.transferOwnership(req.getFromMemberId(), req.getToMemberId());
            return new TransferKeysRes(transferred);
        });
    }

    @Override
    public ResetPasswordRes resetPassword(ResetPasswordReq req) {
        return guard("resetPassword", () -> {
            Member member = requireMember(req.getId());
            String generated = null;
            String raw = req.getNewPassword();
            if (raw == null || raw.isBlank()) {
                generated = ZoneRandomUtils.randomString(12);
                raw = generated;
            }
            assertPasswordValid(raw);
            member.setPasswordHash(encoder.encode(raw));
            memberRepository.update(member);
            sessionTokenGateway.revokeAllForUser(String.valueOf(member.getId()));
            return new ResetPasswordRes(member.getId(), generated);
        });
    }

    @Override
    public ChangePasswordRes changePassword(long memberId, ChangePasswordReq req) {
        return guard("changePassword", () -> {
            Member member = requireMember(memberId);
            if (member.getPasswordHash() == null
                    || !encoder.matches(req.getOldPassword(), member.getPasswordHash())) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "原密码不正确");
            }
            assertPasswordValid(req.getNewPassword());
            member.setPasswordHash(encoder.encode(req.getNewPassword()));
            memberRepository.update(member);
            sessionTokenGateway.revokeAllForUser(String.valueOf(member.getId()));
            return new ChangePasswordRes(member.getId());
        });
    }

    @Override
    public MemberRes bindIdentity(long memberId, String source, String externalId, String displayName) {
        return guard("bindIdentity", () -> {
            Member member = requireMember(memberId);
            try {
                LoginIdentity.assertSourceSupported(source);
            } catch (IllegalStateException e) {
                // domain 框架纯净约定：实体 ISE 在 service 调用边界翻译为定码异常
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID, e.getMessage());
            }
            LoginIdentity existing = loginIdentityRepository.findByExternal(source, externalId);
            if (existing != null && !existing.getMemberId().equals(member.getId())) {
                throw new ZoneBusinessException(BusinessError.DATA_CONFLICT,
                        "该外部身份已绑定其他成员: " + source + "/" + externalId);
            }
            if (existing != null) {
                return toRes(member, teamMemberRepository.listByMember(member.getId()), teamNameMap(),
                        apiKeyRepository.countByOwnerGrouped().getOrDefault(member.getId(), 0L));
            }
            LoginIdentity identity = new LoginIdentity();
            identity.setMemberId(member.getId());
            identity.setSource(source);
            identity.setExternalId(externalId);
            identity.setDisplayName(displayName);
            loginIdentityRepository.save(identity);
            return toRes(member, teamMemberRepository.listByMember(member.getId()), teamNameMap(),
                    apiKeyRepository.countByOwnerGrouped().getOrDefault(member.getId(), 0L));
        });
    }

    @Override
    public MemberRes unbindIdentity(long memberId, long identityId) {
        return guard("unbindIdentity", () -> {
            Member member = requireMember(memberId);
            LoginIdentity target = loginIdentityRepository.listByMember(memberId).stream()
                    .filter(i -> i.getId() != null && i.getId() == identityId)
                    .findFirst()
                    .orElseThrow(() -> new ZoneBusinessException(BusinessError.DATA_NOT_FOUND,
                            "登录身份不存在或不属于该成员: " + identityId));
            loginIdentityRepository.deleteById(target.getId());
            return toRes(member, teamMemberRepository.listByMember(memberId), teamNameMap(),
                    apiKeyRepository.countByOwnerGrouped().getOrDefault(member.getId(), 0L));
        });
    }

    // ===== 内部 =====

    /** 团队范围守卫：系统路径（同步/启动）旁路；团队管理员限管辖团队（US3）。 */
    private void assertScope(Long teamId) {
        ActorContext actor = ActorContextHolder.current();
        if (actor == null || actor.inScope(teamId)) {
            return;
        }
        throw new ZoneBusinessException(BusinessError.FORBIDDEN, "无权限操作该团队资源");
    }

    private Member requireMember(Long id) {
        if (id == null) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "成员 id 必填");
        }
        Member member = memberRepository.findById(id);
        if (member == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "成员不存在: " + id);
        }
        return member;
    }

    private void assertPasswordValid(String password) {
        if (password == null || password.isBlank()) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "密码必填");
        }
        int bytes = password.getBytes(StandardCharsets.UTF_8).length;
        if (bytes < PASSWORD_MIN_BYTES || bytes > PASSWORD_MAX_BYTES) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "密码长度需在 8–72 字节之间");
        }
    }

    /** 手机号/邮箱名册内唯一：任一识别键被其他成员占用即冲突（FR-007）。 */
    private void assertPhoneEmailFree(String phone, String email, Long selfId) {
        String p = blankToNull(phone);
        String e = blankToNull(email);
        if (p == null && e == null) {
            return;
        }
        for (Member hit : memberRepository.findByPhoneOrEmail(p, e)) {
            if (selfId == null || !hit.getId().equals(selfId)) {
                throw new ZoneBusinessException(BusinessError.DATA_CONFLICT,
                        "手机号/邮箱已被成员占用: " + hit.getUsername());
            }
        }
    }

    private String validateRole(String role, String defaultIfBlank) {
        if (role == null || role.isBlank()) {
            return defaultIfBlank;
        }
        if (!ROLES.contains(role)) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "非法全局角色: " + role);
        }
        return role;
    }

    private Map<Long, String> teamNameMap() {
        Map<Long, String> names = new HashMap<>();
        for (Team t : teamRepository.findAll()) {
            names.put(t.getId(), t.getName());
        }
        return names;
    }

    private MemberRes toRes(Member m, List<TeamMember> memberships, Map<Long, String> teamNames, long keyCount) {
        List<MemberRes.TeamRef> teams = memberships.stream()
                .map(tm -> new MemberRes.TeamRef(tm.getTeamId(),
                        teamNames.getOrDefault(tm.getTeamId(), null), tm.getTeamRole()))
                .toList();
        return new MemberRes(m.getId(), m.getUsername(), m.getName(), m.getPhone(), m.getEmail(),
                m.getGlobalRole(), m.getStatus(), m.getSource(),
                m.getLastLoginAt() == null ? null : m.getLastLoginAt().toString(),
                keyCount, teams);
    }

    private String blankToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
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

    @Override
    public java.util.List<Long> memberTeamIds(long memberId) {
        return teamMemberRepository.listByMember(memberId).stream()
                .map(com.zone.llmgateway.domain.entity.TeamMember::getTeamId)
                .filter(java.util.Objects::nonNull)
                .toList();
    }
}

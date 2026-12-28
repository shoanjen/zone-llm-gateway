package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.domain.entity.LoginIdentity;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.gateway.IdentityAuthProvider;
import com.zone.llmgateway.domain.gateway.SessionTokenGateway;
import com.zone.llmgateway.domain.repository.LoginIdentityRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.LoginGuardRepository;
import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.request.LoginCmd;
import com.zone.llmgateway.service.request.OAuthLoginCmd;
import com.zone.llmgateway.service.response.AdminMeRes;
import com.zone.llmgateway.service.response.LogoutRes;
import com.zone.llmgateway.service.response.LoginRes;
import com.zone.llmgateway.service.service.AdminAuthAppService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理面认证应用服务实现（spec admin-api R1）：登录校验 + 连续 5 次失败锁定 10 分钟。
 * 业务规则在此；会话令牌签发/吊销经 domain 防腐网关 SessionTokenGateway（infra 实现 suite 门面）。
 */
@Service
@RequiredArgsConstructor
public class AdminAuthAppServiceImpl implements AdminAuthAppService {

    private static final int MAX_FAILS = 5;
    private static final Duration LOCK_TTL = Duration.ofMinutes(10);

    private final MemberRepository memberRepository;
    private final LoginGuardRepository loginGuard;
    private final SessionTokenGateway sessionTokenGateway;
    private final LoginIdentityRepository loginIdentityRepository;
    private final List<IdentityAuthProvider> providers;
    /** 批 4 US4：认证事件显式发射（research D4——不入切面序列化路径，口令零出现） */
    private final com.zone.llmgateway.domain.gateway.AuditSink auditSink;

    private final org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder encoder =
            new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();

    /**
     * 登录校验并签发会话令牌；失败抛 ZoneBusinessException（全局 advice 统一翻译为 ZoneResult 失败体）。
     */
    public LoginRes login(LoginCmd cmd) {
        return guard("login", () -> doLogin(cmd));
    }

    private LoginRes doLogin(LoginCmd cmd) {
        String username = cmd.username();
        String password = cmd.password();
        String clientIp = cmd.clientIp();
        long lockedUntil = loginGuard.lockedUntilEpochMs(clientIp);
        int fails = loginGuard.failCount(clientIp);
        if (fails >= MAX_FAILS && lockedUntil > System.currentTimeMillis()) {
            throw new ZoneBusinessException(BusinessError.FORBIDDEN,
                    "登录失败次数过多，请 " + ((lockedUntil - System.currentTimeMillis()) / 1000) + " 秒后重试");
        }
        Member user = memberRepository.findByUsername(username);
        if (user == null || !user.isActive() || !encoder.matches(password, user.getPasswordHash())) {
            int failsNow = loginGuard.recordFail(clientIp);
            emitAuth(null, username, clientIp, "login_fail",
                    "{\"username\":\"" + username + "\",\"ip\":\"" + clientIp + "\",\"fails\":" + failsNow + "}");
            if (failsNow >= MAX_FAILS) {
                emitAuth(null, username, clientIp, "lockout_triggered",
                        "{\"username\":\"" + username + "\",\"ip\":\"" + clientIp + "\",\"lockSeconds\":" + LOCK_TTL.toSeconds() + "}");
            }
            throw new ZoneBusinessException(BusinessError.UNAUTHORIZED, "用户名或密码错误");
        }
        loginGuard.clear(clientIp);
        memberRepository.recordLogin(user.getId(), LocalDateTime.now());
        emitAuth(user.getId(), user.getUsername(), clientIp, "login_success",
                "{\"username\":\"" + user.getUsername() + "\",\"ip\":\"" + clientIp + "\",\"kicksOldSession\":true}");
        // suite 会话令牌（Redis 可吊销，zone.middleware.security.token.ttl=2h，单设备=签发即吊销旧令牌）；globalRole 随载荷快照
        String token = sessionTokenGateway.issue(String.valueOf(user.getId()), user.getUsername(), user.getGlobalRole());
        return new LoginRes(token, user.getUsername());
    }

    /**
     * 外部身份登录（US7 账号合并，research D9）：code 换身份 → (source,external_id) 命中即登录；
     * 未命中按 phone/email 唯一命中自动绑定、零命中建档、多命中 BIZ-7006 拒绝静默合并。IP 锁复用。
     */
    @Override
    public LoginRes oauthLogin(OAuthLoginCmd cmd) {
        return guard("oauthLogin", () -> doOauthLogin(cmd));
    }

    private LoginRes doOauthLogin(OAuthLoginCmd cmd) {
        String clientIp = cmd.clientIp();
        long lockedUntil = loginGuard.lockedUntilEpochMs(clientIp);
        int fails = loginGuard.failCount(clientIp);
        if (fails >= MAX_FAILS && lockedUntil > System.currentTimeMillis()) {
            throw new ZoneBusinessException(BusinessError.FORBIDDEN,
                    "登录失败次数过多，请 " + ((lockedUntil - System.currentTimeMillis()) / 1000) + " 秒后重试");
        }
        IdentityAuthProvider provider = providerOf(cmd.source());
        IdentityAuthProvider.ExternalIdentity ext;
        try {
            ext = provider.exchangeIdentity(cmd.code(), cmd.redirectUri());
        } catch (RuntimeException e) {
            int failsNow = loginGuard.recordFail(clientIp);
            emitAuth(null, cmd.source() + ":oauth", clientIp, "login_fail",
                    "{\"reason\":\"identity_unavailable\",\"ip\":\"" + clientIp + "\",\"fails\":" + failsNow + "}");
            throw new ZoneBusinessException(GatewayBizError.IDENTITY_SOURCE_UNAVAILABLE,
                    "身份源认证失败: " + e.getMessage());
        }
        LoginIdentity identity = loginIdentityRepository.findByExternal(cmd.source(), ext.externalId());
        Member member;
        if (identity != null) {
            member = memberRepository.findById(identity.getMemberId());
        } else {
            List<Member> hits = memberRepository.findByPhoneOrEmail(ext.phone(), ext.email());
            if (hits.size() > 1) {
                // 多命中（不同成员各占手机/邮箱，或脏数据）：拒绝静默合并，留管理员裁决（FR-034）
                throw new ZoneBusinessException(GatewayBizError.IDENTITY_MERGE_CONFLICT,
                        "识别键命中多名成员，请联系管理员处理");
            }
            if (hits.size() == 1) {
                member = hits.get(0);
            } else {
                member = createExternalMember(cmd.source(), ext);
            }
            LoginIdentity bind = new LoginIdentity();
            bind.setMemberId(member.getId());
            bind.setSource(cmd.source());
            bind.setExternalId(ext.externalId());
            bind.setExternalUnionId(ext.unionId());
            bind.setDisplayName(ext.displayName());
            loginIdentityRepository.save(bind);
        }
        if (member == null || !member.isActive()) {
            int failsNow = loginGuard.recordFail(clientIp);
            emitAuth(member == null ? null : member.getId(), member == null ? "external" : member.getUsername(),
                    clientIp, "login_fail",
                    "{\"reason\":\"member_inactive\",\"ip\":\"" + clientIp + "\",\"fails\":" + failsNow + "}");
            throw new ZoneBusinessException(BusinessError.UNAUTHORIZED, "成员不存在或已停用");
        }
        loginGuard.clear(clientIp);
        memberRepository.recordLogin(member.getId(), LocalDateTime.now());
        String token = sessionTokenGateway.issue(String.valueOf(member.getId()), member.getUsername(), member.getGlobalRole());
        return new LoginRes(token, member.getUsername());
    }

    /** 外部登录零命中建档：source=平台、username=external、无口令（外部登录）。 */
    private Member createExternalMember(String source, IdentityAuthProvider.ExternalIdentity ext) {
        Member member = new Member();
        member.setUsername(Member.externalUsername(source, ext.externalId()));
        member.setName(ext.displayName() == null || ext.displayName().isBlank()
                ? source + "-" + ext.externalId() : ext.displayName());
        member.setPhone(ext.phone());
        member.setEmail(ext.email());
        member.setGlobalRole(Member.ROLE_MEMBER);
        member.setStatus(1);
        member.setSource(source);
        try {
            memberRepository.save(member);
        } catch (DuplicateKeyException e) {
            // 并发首登：同 username 已建 → 归并冲突码（人工裁决）
            throw new ZoneBusinessException(GatewayBizError.IDENTITY_MERGE_CONFLICT,
                    "登录账号并发冲突: " + member.getUsername());
        }
        return member;
    }

    private IdentityAuthProvider providerOf(String source) {
        for (IdentityAuthProvider p : providers) {
            if (p.source().equals(source)) {
                return p;
            }
        }
        throw new ZoneBusinessException(GatewayBizError.IDENTITY_SOURCE_UNAVAILABLE, "身份源适配器未装配: " + source);
    }

    /**
     * 登出：吊销当前令牌（spec「登出即时吊销」）。
     */
    public LogoutRes logout(String token) {
        return guard("logout", () -> doLogout(token));
    }

    private LogoutRes doLogout(String token) {
        sessionTokenGateway.revoke(token);
        return new LogoutRes(java.time.LocalDateTime.now().toString());
    }

    /**
     * 强制下线：吊销某管理员全部在线会话（禁用/改密场景接线，spec「禁用强制下线」）。
     */
    public void revokeAllSessions(Long adminUserId) {
        guardRun("revokeAllSessions", () -> doRevokeAllSessions(adminUserId));
    }

    private void doRevokeAllSessions(Long adminUserId) {
        sessionTokenGateway.revokeAllForUser(String.valueOf(adminUserId));
        var actor = com.zone.llmgateway.service.manager.ActorContextHolder.current();
        emit(actor == null ? null : actor.memberId(),
                actor == null ? "system" : actor.username(),
                null, "session_revoked",
                "{\"targetMemberId\":" + adminUserId + ",\"kind\":\"forced_reset\"}");
    }

    /** 认证事件统一发射口（fail-open：审计故障不影响认证结果；resourceType=auth，result 恒 OK）。 */
    private void emitAuth(Long memberId, String actorName, String clientIp, String action, String summary) {
        emit(memberId, actorName, clientIp, action, summary);
    }

    private void emit(Long memberId, String actorName, String clientIp, String action, String summary) {
        try {
            auditSink.record(new com.zone.llmgateway.domain.valueobject.AuditEntry(
                    memberId, actorName,
                    memberId == null && "system".equals(actorName)
                            ? com.zone.llmgateway.domain.valueobject.AuditEntry.KIND_SYSTEM
                            : com.zone.llmgateway.domain.valueobject.AuditEntry.KIND_MEMBER,
                    action, "auth", "auth:" + actorName, summary,
                    com.zone.llmgateway.domain.valueobject.AuditEntry.RESULT_OK,
                    null, clientIp,
                    com.zone.middleware.log.ZoneTraceContext.getTraceId(),
                    com.zone.middleware.log.ZoneTraceContext.getReqId()));
        } catch (RuntimeException ignored) {
            // fail-open
        }
    }

    /**
     * 当前会话信息；session 缺失视为未认证（签名链 requireLogin 已拦截，此处防御性兜底）。
     */
    public AdminMeRes currentSession(AdminSession session) {
        return guard("currentSession", () -> doCurrentSession(session));
    }

    private AdminMeRes doCurrentSession(AdminSession session) {
        if (session == null || session.userId() == null) {
            throw new ZoneBusinessException(BusinessError.UNAUTHORIZED, "未登录或会话已过期");
        }
        try {
            return new AdminMeRes(Long.parseLong(session.userId()), session.username(), null, null, java.util.List.of());
        } catch (NumberFormatException e) {
            throw new ZoneBusinessException(BusinessError.UNAUTHORIZED, "会话载荷非法");
        }
    }

    /** 登录锁定阈值（连续失败 5 次）。 */
    public int maxFails() {
        return guard("maxFails", () -> doMaxFails());
    }

    private int doMaxFails() {
        return MAX_FAILS;
    }

    /** 登录锁定时长（10 分钟）。 */
    public Duration lockTtl() {
        return guard("lockTtl", () -> doLockTtl());
    }

    private Duration doLockTtl() {
        return LOCK_TTL;
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }

    private void guardRun(String method, Runnable action) {
        guard(method, () -> {
            action.run();
            return null;
        });
    }
}

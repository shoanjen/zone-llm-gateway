package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.gateway.SessionTokenGateway;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.LoginGuardRepository;
import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.request.LoginCmd;
import com.zone.llmgateway.service.response.AdminMeRes;
import com.zone.llmgateway.service.response.LogoutRes;
import com.zone.llmgateway.service.response.LoginRes;
import com.zone.llmgateway.service.service.AdminAuthAppService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;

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
            loginGuard.recordFail(clientIp);
            throw new ZoneBusinessException(BusinessError.UNAUTHORIZED, "用户名或密码错误");
        }
        loginGuard.clear(clientIp);
        memberRepository.recordLogin(user.getId(), LocalDateTime.now());
        // suite 会话令牌（Redis 可吊销，zone.middleware.security.token.ttl=2h，单设备=签发即吊销旧令牌）；globalRole 随载荷快照
        String token = sessionTokenGateway.issue(String.valueOf(user.getId()), user.getUsername(), user.getGlobalRole());
        return new LoginRes(token, user.getUsername());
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

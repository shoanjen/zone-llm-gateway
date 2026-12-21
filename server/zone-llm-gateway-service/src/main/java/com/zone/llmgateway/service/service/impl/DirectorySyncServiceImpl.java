package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.IdentitySource;
import com.zone.llmgateway.domain.entity.LoginIdentity;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.SyncRun;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.gateway.IdentityAuthProvider;
import com.zone.llmgateway.domain.gateway.SessionTokenGateway;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.IdentitySourceRepository;
import com.zone.llmgateway.domain.repository.LoginIdentityRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.SyncRunRepository;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.converter.SyncRunConverter;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.SyncRunRes;
import com.zone.llmgateway.service.service.DirectorySyncService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 通讯录同步用例实现（US6，research D8）：全量比对——
 * ① 部门→团队：按 (source, external_id) 幂等 upsert；部门消失→团队停用（项目不动，人工迁移）；
 * ② 成员→登录身份：external_id 定位既有成员绑定/新建 SYNC 成员；一人多部门→多团队归属重建；
 * ③ 离职：本 source 登录身份集合中通讯录缺失者→成员停用+密钥级联停用+会话吊销；
 * ④ 本地创建成员/团队不受影响。报告落 gw_sync_run（计数+耗时+失败原因）。
 */
@Service
public class DirectorySyncServiceImpl implements DirectorySyncService {

    private final IdentitySourceRepository identitySourceRepository;
    private final List<IdentityAuthProvider> providers;
    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final MemberRepository memberRepository;
    private final LoginIdentityRepository loginIdentityRepository;
    private final ApiKeyRepository apiKeyRepository;
    private final SessionTokenGateway sessionTokenGateway;
    private final SyncRunRepository syncRunRepository;
    private final SyncRunConverter syncRunConverter;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public DirectorySyncServiceImpl(IdentitySourceRepository identitySourceRepository,
                                    List<IdentityAuthProvider> providers,
                                    TeamRepository teamRepository,
                                    TeamMemberRepository teamMemberRepository,
                                    MemberRepository memberRepository,
                                    LoginIdentityRepository loginIdentityRepository,
                                    ApiKeyRepository apiKeyRepository,
                                    SessionTokenGateway sessionTokenGateway,
                                    SyncRunRepository syncRunRepository,
                                    SyncRunConverter syncRunConverter) {
        this.identitySourceRepository = identitySourceRepository;
        this.providers = providers;
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.memberRepository = memberRepository;
        this.loginIdentityRepository = loginIdentityRepository;
        this.apiKeyRepository = apiKeyRepository;
        this.sessionTokenGateway = sessionTokenGateway;
        this.syncRunRepository = syncRunRepository;
        this.syncRunConverter = syncRunConverter;
    }

    @Override
    public SyncRunRes sync(String sourceType, boolean manual) {
        return guard("sync", () -> doSync(sourceType, manual));
    }

    /**
     * 周期调度入口：逐启用身份源判到期触发同步，单源失败留痕不中断。
     */
    @Override
    public List<SyncRunRes> syncDueSources() {
        List<SyncRunRes> executed = new ArrayList<>();
        for (IdentitySource source : identitySourceRepository.findAll()) {
            int interval = source.getSyncIntervalMinutes() == null ? 0 : source.getSyncIntervalMinutes();
            if (interval <= 0 || !source.isEnabled() || source.getCredentialCipher() == null) {
                continue;
            }
            var last = source.getLastSyncAt();
            if (last != null && last.plusMinutes(interval).isAfter(LocalDateTime.now())) {
                continue;
            }
            try {
                executed.add(doSync(source.getType(), false));
            } catch (RuntimeException e) {
                // 定码异常（未配置/不可用）对调度属预期态：留痕跳过，不中断其余源
                ZoneLog.warn("DirectorySyncService", "syncDueSources", "周期同步跳过 {}: {}",
                        source.getType(), e.getMessage());
            }
        }
        return executed;
    }

    private SyncRunRes doSync(String sourceType, boolean manual) {
        IdentitySource source = identitySourceRepository.findByType(sourceType);
        if (source == null || !source.isEnabled() || source.getCredentialCipher() == null) {
            throw new ZoneBusinessException(GatewayBizError.IDENTITY_SOURCE_UNAVAILABLE,
                    "身份源未配置或未启用: " + sourceType);
        }
        IdentityAuthProvider provider = providerOf(sourceType);
        if (provider == null) {
            throw new ZoneBusinessException(GatewayBizError.IDENTITY_SOURCE_UNAVAILABLE,
                    "身份源适配器未装配: " + sourceType);
        }
        SyncRun run = new SyncRun();
        run.setSourceType(sourceType);
        run.setTriggerType(manual ? SyncRun.TRIGGER_MANUAL : SyncRun.TRIGGER_SCHEDULED);
        run.setStatus(SyncRun.STATUS_FAILED);
        run.setStartedAt(LocalDateTime.now());
        try {
            provider.ping();
            List<IdentityAuthProvider.DirectoryDept> depts = provider.listDepartments();
            Map<String, IdentityAuthProvider.DirectoryUser> users = new HashMap<>();
            for (var dept : depts) {
                for (var u : provider.listUsers(dept.externalId())) {
                    users.putIfAbsent(u.externalId(), u);
                }
            }
            syncDepartments(sourceType, depts, run);
            syncMembers(sourceType, users, run);
            disableDeparted(sourceType, users.keySet(), run);
            run.setStatus(SyncRun.STATUS_OK);
            run.setMessage("同步完成");
        } catch (RuntimeException e) {
            run.setMessage("同步失败：" + e.getMessage());
            ZoneLog.warn("DirectorySyncService", "sync", "同步失败 {}: {}", sourceType, e.getMessage());
        }
        run.setFinishedAt(LocalDateTime.now());
        syncRunRepository.save(run);
        // 完成即回写（成败皆回写）：调度到期判定依据，防失败源被每分钟重试轰击外部 API
        identitySourceRepository.updateLastSyncAt(sourceType, run.getFinishedAt());
        return toRes(run);
    }

    /** ① 部门→团队 upsert（本地团队不动；部门消失的同步团队停用）。 */
    private void syncDepartments(String sourceType, List<IdentityAuthProvider.DirectoryDept> depts, SyncRun run) {
        Set<String> liveExternalIds = new HashSet<>();
        for (var dept : depts) {
            liveExternalIds.add(dept.externalId());
            Team team = teamRepository.allBySourceAndExternalId(sourceType, dept.externalId());
            if (team == null) {
                Team t = new Team();
                t.setCode(sourceType.toLowerCase() + "_" + dept.externalId());
                t.setName(dept.name() == null || dept.name().isBlank() ? sourceType + "-" + dept.externalId() : dept.name());
                t.setStatus(1);
                t.setSource(sourceType);
                t.setExternalId(dept.externalId());
                teamRepository.save(t);
                run.setDeptAdded(run.getDeptAdded() + 1);
            } else if (team.getName() == null || !team.getName().equals(dept.name())) {
                Team patch = new Team();
                patch.setId(team.getId());
                patch.setName(dept.name());
                teamRepository.update(patch);
            }
        }
        for (Team t : teamRepository.listBySource(sourceType)) {
            if (t.getExternalId() != null && !liveExternalIds.contains(t.getExternalId()) && t.isActive()) {
                Team patch = new Team();
                patch.setId(t.getId());
                patch.setStatus(0);
                teamRepository.update(patch);
                run.setDeptDisabled(run.getDeptDisabled() + 1);
            }
        }
    }

    /** ② 成员→登录身份/团队归属（SYNC 成员或既有绑定者；一人多部门→多团队）。 */
    private void syncMembers(String sourceType, Map<String, IdentityAuthProvider.DirectoryUser> users, SyncRun run) {
        Map<Long, Set<Long>> teamByMember = new HashMap<>();
        for (var user : users.values()) {
            LoginIdentity identity = loginIdentityRepository.findByExternal(sourceType, user.externalId());
            Member member;
            boolean isNew = false;
            if (identity != null) {
                member = memberRepository.findById(identity.getMemberId());
                if (member == null) {
                    continue;
                }
                run.setMemberUpdated(run.getMemberUpdated() + 1);
            } else {
                member = createSyncMember(sourceType, user);
                run.setMemberAdded(run.getMemberAdded() + 1);
                isNew = true;
            }
            LoginIdentity li = identity != null ? identity : new LoginIdentity();
            li.setMemberId(member.getId());
            li.setSource(sourceType);
            li.setExternalId(user.externalId());
            li.setExternalUnionId(user.unionId());
            li.setDisplayName(user.displayName());
            if (isNew) {
                loginIdentityRepository.save(li);
            }
            for (var dept : user.deptExternalIds()) {
                Team team = teamRepository.allBySourceAndExternalId(sourceType, dept);
                if (team != null) {
                    teamByMember.computeIfAbsent(member.getId(), k -> new HashSet<>()).add(team.getId());
                }
            }
        }
        // 全量重建归属（仅 SYNC 成员/绑定者；本地成员团队不动）
        for (var entry : teamByMember.entrySet()) {
            List<TeamMember> memberships = new ArrayList<>();
            for (Long teamId : entry.getValue()) {
                TeamMember tm = new TeamMember();
                tm.setTeamId(teamId);
                tm.setMemberId(entry.getKey());
                tm.setTeamRole(TeamMember.ROLE_MEMBER);
                memberships.add(tm);
            }
            teamMemberRepository.replaceForMember(entry.getKey(), memberships);
        }
    }

    /** SYNC 成员新建（BCrypt 随机口令不可用——外部登录；username=source_external）。 */
    private Member createSyncMember(String sourceType, IdentityAuthProvider.DirectoryUser user) {
        Member member = new Member();
        member.setUsername(Member.externalUsername(sourceType, user.externalId()));
        member.setName(user.displayName() == null || user.displayName().isBlank()
                ? sourceType + "-" + user.externalId() : user.displayName());
        member.setPhone(user.phone());
        member.setEmail(user.email());
        member.setGlobalRole(Member.ROLE_MEMBER);
        member.setStatus(1);
        member.setSource(Member.SOURCE_SYNC);
        try {
            memberRepository.save(member);
        } catch (DuplicateKeyException e) {
            throw new ZoneBusinessException(BusinessError.DATA_CONFLICT,
                    "同步成员账号冲突: " + member.getUsername());
        }
        return member;
    }

    /** ③ 离职停用（本 source 登录身份中通讯录缺失者）。 */
    private void disableDeparted(String sourceType, Set<String> liveExternalIds, SyncRun run) {
        for (LoginIdentity identity : loginIdentityRepository.listBySource(sourceType)) {
            if (liveExternalIds.contains(identity.getExternalId())) {
                continue;
            }
            Member member = memberRepository.findById(identity.getMemberId());
            if (member == null || !member.isActive()) {
                continue;
            }
            // 本地混合身份保护：同一成员还有其他 source 绑定且在通讯录中存活 → 不停用
            boolean aliveElsewhere = loginIdentityRepository.listByMember(member.getId()).stream()
                    .anyMatch(li -> !li.getSource().equals(sourceType)
                            && liveExternalIds.contains(li.getExternalId()));
            if (aliveElsewhere) {
                continue;
            }
            member.disable();
            memberRepository.update(member);
            apiKeyRepository.disableAllOfMember(member.getId());
            sessionTokenGateway.revokeAllForUser(String.valueOf(member.getId()));
            run.setMemberDisabled(run.getMemberDisabled() + 1);
            run.setKeysDisabled(orZero(run.getKeysDisabled()) + (int) apiKeyRepository.countByOwner(member.getId()));
        }
    }

    private SyncRunRes toRes(SyncRun run) {
        return syncRunConverter.toRes(run);
    }

    private int orZero(Integer v) {
        return v == null ? 0 : v;
    }

    /** 适配器按 source 现查（不做启动期固化映射——装配期 source 可能未定，如测试替身）。 */
    private IdentityAuthProvider providerOf(String sourceType) {
        for (IdentityAuthProvider p : providers) {
            if (sourceType.equals(p.source())) {
                return p;
            }
        }
        return null;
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

    /**
     * 同步历史分页（sourceType 可空查全部）。
     */
    @Override
    public PageRes<SyncRunRes> syncRunsPage(String sourceType, long page, long size) {
        return guard("syncRunsPage", () -> {
            var result = syncRunRepository.page(sourceType,
                    new com.zone.llmgateway.domain.repository.PageQuery(page, size, null));
            return new PageRes<>(syncRunConverter.toResList(result.records()), result.total());
        });
    }
}

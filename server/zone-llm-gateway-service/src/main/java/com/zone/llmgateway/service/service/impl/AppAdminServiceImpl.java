package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.common.util.ApiKeyManager;
import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.gateway.CredentialGateway;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.domain.repository.*;
import com.zone.llmgateway.service.converter.ApiKeyConverter;
import com.zone.llmgateway.service.converter.AppConverter;
import com.zone.llmgateway.service.request.*;
import com.zone.llmgateway.service.response.ApiKeyRes;
import com.zone.llmgateway.service.response.AppRes;
import com.zone.llmgateway.service.response.KeyIssuedRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.AppAdminService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Objects;
import java.util.List;
import java.util.Map;

/**
 * 应用与密钥管理用例（FR-04 / spec admin-api R2）：密钥明文仅签发时返回一次，库中只存哈希。
 * 业务规则（app_code 唯一、owner 不可改、绑定须启用路由）在领域实体与用例校验中。
 */
@Service
@RequiredArgsConstructor
public class AppAdminServiceImpl implements AppAdminService {

    private final AppRepository appRepository;
    private final ApiKeyRepository apiKeyRepository;
    private final RouteRepository routeRepository;
    private final TeamRepository teamRepository;
    private final MemberRepository memberRepository;
    private final CredentialGateway credentialGateway;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactionTemplate;
    private final AppConverter appConverter;
    private final ApiKeyConverter apiKeyConverter;
    private final com.zone.llmgateway.service.manager.KeyIssuer keyIssuer;
    private final com.zone.llmgateway.service.service.ApprovalService approvalService;

    // ---- 应用 ----
    /** 应用分页：keyword 匹配 name/appCode，按创建倒序。 */
    public PageRes<AppRes> page(AppPageReq req) {
        return guard("page", () -> doPage(req));
    }

    private PageRes<AppRes> doPage(AppPageReq req) {
        PageResult<App> result = appRepository.page(new PageQuery(req.getPage(), req.getSize(), req.getKeyword()));
        Map<Long, Route> routeById = routeNameMap(
                result.records().stream().map(App::getDefaultRouteId).toList());
        Map<Long, Long> keyCounts = apiKeyRepository.countByApp();
        Map<Long, String> teamNames = teamNameMap(result.records().stream().map(App::getTeamId).toList());
        List<AppRes> records = new ArrayList<>();
        for (App a : result.records()) {
            Route defRoute = a.getDefaultRouteId() == null ? null : routeById.get(a.getDefaultRouteId());
            records.add(appConverter.toRes(a, defRoute, keyCounts.getOrDefault(a.getId(), 0L),
                    a.getTeamId() == null ? null : teamNames.get(a.getTeamId())));
        }
        return new PageRes<>(records, result.total());
    }
    /** 创建应用：登记限流/配额基线，可同时绑定默认路由。 */
    public AppRes create(AppUpsertReq req) {
        return guard("create", () -> doCreate(req));
    }

    private AppRes doCreate(AppUpsertReq req) {
        App app = new App();
        app.setAppCode(req.getAppCode());
        app.setName(req.getName());
        app.setQpmLimit(req.getQpmLimit());
        app.setConcurrencyLimit(req.getConcurrencyLimit());
        app.setDailyTokenQuota(req.getDailyTokenQuota());
        app.setMonthlyTokenQuota(req.getMonthlyTokenQuota());
        app.setRemark(req.getRemark());
        applyTeamBinding(app, req.getTeamId());
        assertScope(app.getTeamId());
        if (appRepository.existsByAppCode(app.getAppCode())) {
            throw new ZoneBusinessException(BusinessError.DATA_CONFLICT, "app_code 已存在: " + app.getAppCode());
        }
        app.setId(null);
        if (app.getStatus() == null) {
            app.setStatus(1);
        }
        appRepository.save(app);
        invalidateConfig();
        return appConverter.toRes(app, null, null, teamNameOf(app.getTeamId()));
    }
    /** 更新应用：部分更新语义（null 字段保持原值，appCode 不可改）。 */
    public AppRes update(AppUpsertReq req) {
        return guard("update", () -> doUpdate(req));
    }

    private AppRes doUpdate(AppUpsertReq req) {
        App old = appRepository.requireById(req.getId());
        assertScope(old.getTeamId());
        App patch = new App();
        patch.setId(req.getId());
        patch.setName(req.getName());
        patch.setStatus(req.getStatus());
        patch.setQpmLimit(req.getQpmLimit());
        patch.setConcurrencyLimit(req.getConcurrencyLimit());
        patch.setDailyTokenQuota(req.getDailyTokenQuota());
        patch.setMonthlyTokenQuota(req.getMonthlyTokenQuota());
        patch.setRemark(req.getRemark());
        if (req.getTeamId() != null) {
            requireTeam(req.getTeamId());
            assertScope(req.getTeamId());
            patch.setTeamId(req.getTeamId());
        }
        patch.setAppCode(null); // app_code 不可改
        appRepository.update(patch);
        invalidateConfig();
        App reloaded = appRepository.requireById(req.getId());
        return appConverter.toRes(reloaded, null, null, teamNameOf(reloaded.getTeamId()));
    }
    /** 删除应用：连同其密钥一并失效。 */
    public DeletedRes delete(IdReq req) {
        return guard("delete", () -> doDelete(req));
    }

    private DeletedRes doDelete(IdReq req) {
        App old = appRepository.requireById(req.getId());
        assertScope(old.getTeamId());
        List<ApiKey> keys = apiKeyRepository.findByApp(req.getId());
        transactionTemplate.executeWithoutResult(tx -> {
            appRepository.deleteById(req.getId());
            for (ApiKey key : keys) {
                apiKeyRepository.deleteById(key.getId());
            }
        });
        keys.forEach(this::invalidateCredential); // 缓存失效与事件均在事务提交后
        invalidateConfig();
        return new DeletedRes(req.getId(), "app");
    }

    /**
     * 设置/清除应用默认路由（routeId=null 清除；非 null 校验存在且启用）。
     */
    public AppRes setDefaultRoute(AppDefaultRouteReq req) {
        return guard("setDefaultRoute", () -> doSetDefaultRoute(req));
    }

    private AppRes doSetDefaultRoute(AppDefaultRouteReq req) {
        App app = appRepository.requireById(req.getId());
        if (req.getRouteId() != null) {
            requireEnabledRoute(req.getRouteId());
        }
        appRepository.setDefaultRoute(req.getId(), req.getRouteId());
        invalidateConfig();
        return appConverter.toRes(appRepository.requireById(req.getId()));
    }

    // ---- 密钥 ----
    /** 密钥分页：keyword 匹配名称/掩码前缀/归属人，status 过滤，签发时间倒序。 */
    public PageRes<ApiKeyRes> keys(KeyPageReq req) {
        return guard("keys", () -> doKeys(req));
    }

    private PageRes<ApiKeyRes> doKeys(KeyPageReq req) {
        appRepository.requireById(req.getAppId());
        PageResult<ApiKey> result = apiKeyRepository.pageByApp(
                new ApiKeyRepository.KeyPageQuery(req.getAppId(), req.getPage(), req.getSize(), req.getKeyword(), req.getStatus()));
        Map<Long, Route> routeById = routeNameMap(
                result.records().stream().map(ApiKey::getRouteId).toList());
        Map<Long, Member> memberById = memberNameMap(
                result.records().stream().map(ApiKey::getOwnerMemberId).toList());
        List<ApiKeyRes> records = new ArrayList<>();
        for (ApiKey k : result.records()) {
            Route boundRoute = k.getRouteId() == null ? null : routeById.get(k.getRouteId());
            Member owner = k.getOwnerMemberId() == null ? null : memberById.get(k.getOwnerMemberId());
            records.add(apiKeyConverter.toRes(k, boundRoute,
                    owner == null ? null : owner.getName(),
                    owner == null ? null : owner.getUsername()));
        }
        return new PageRes<>(records, result.total());
    }

    /**
     * 签发密钥：明文仅本次返回；归属人/路由覆盖按实体规则校验。
     */
    public com.zone.llmgateway.service.response.IssueOutcomeRes issueKey(KeyIssueReq req) {
        return guard("issueKey", () -> doIssueKey(req));
    }

    private com.zone.llmgateway.service.response.IssueOutcomeRes doIssueKey(KeyIssueReq req) {
        assertAppScope(req.getAppId());
        App app = appRepository.requireById(req.getAppId());
        if (app.requiresApprovalForKeyIssue()) {
            var row = approvalService.submitKeyIssue(req, currentMemberId());
            return new com.zone.llmgateway.service.response.IssueOutcomeRes("REQUEST", null, row.id(),
                    "已提交接入申请，待审批通过后由申请人领取明文");
        }
        return new com.zone.llmgateway.service.response.IssueOutcomeRes("ISSUED", doIssueNow(req), null, null);
    }

    /** 即时签发核心（门槛关闭路径与历史行为一致）：委托 KeyIssuer 单一路径。 */
    private KeyIssuedRes doIssueNow(KeyIssueReq req) {
        requireOwnerValid(req.getOwner());
        if (req.getRouteId() != null) {
            requireEnabledRoute(req.getRouteId());
        }
        ActorContext actor = ActorContextHolder.current();
        return keyIssuer.issue(req.getAppId(), req.getName(), req.getOwner(), req.getRouteId(), req.getExpireAt(),
                req.getQpmLimit(), req.getConcurrencyLimit(), req.getDailyTokenQuota(),
                actor == null ? null : actor.memberId(), actor == null ? null : actor.memberId(),
                actor == null ? "system" : actor.username());
    }

    /** 设置密钥级路由覆盖（三层解析 KEY 级； */
    public ApiKeyRes setKeyRoute(KeyRouteReq req) {
        return guard("setKeyRoute", () -> doSetKeyRoute(req));
    }

    private ApiKeyRes doSetKeyRoute(KeyRouteReq req) {
        ApiKey key = apiKeyRepository.requireById(req.getKeyId());
        assertAppScope(key.getAppId());
        if (req.getRouteId() != null) {
            requireEnabledRoute(req.getRouteId());
        }
        apiKeyRepository.setRouteOverride(req.getKeyId(), req.getRouteId());
        invalidateCredential(key);
        invalidateConfig();
        return postState(key.getId());
    }
    /** 密钥移交：owner 入参=成员 id（FR-009；历史用量保留原归属，存量手填文本保留展示）。 */
    public ApiKeyRes setKeyOwner(KeyOwnerReq req) {
        return guard("setKeyOwner", () -> doSetKeyOwner(req));
    }

    private ApiKeyRes doSetKeyOwner(KeyOwnerReq req) {
        ApiKey key = apiKeyRepository.requireById(req.getKeyId());
        if (req.getOwner() == null || req.getOwner().isBlank()) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "owner（成员 id）必填");
        }
        long ownerId;
        try {
            ownerId = Long.parseLong(req.getOwner().trim());
        } catch (NumberFormatException e) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "owner 须为成员 id（FR-009 升级为成员移交）");
        }
        Member target = memberRepository.findById(ownerId);
        if (target == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "成员不存在: " + req.getOwner());
        }
        assertAppScope(key.getAppId());
        apiKeyRepository.updateOwnerMember(req.getKeyId(), ownerId);
        invalidateCredential(key);
        invalidateConfig();
        return postState(key.getId());
    }
    /** 启停密钥：禁用即时生效（数据面调用即 401）。 */
    public ApiKeyRes setKeyStatus(KeyStatusReq req) {
        return guard("setKeyStatus", () -> doSetKeyStatus(req));
    }

    private ApiKeyRes doSetKeyStatus(KeyStatusReq req) {
        ApiKey key = apiKeyRepository.requireById(req.getKeyId());
        assertAppScope(key.getAppId());
        apiKeyRepository.setStatus(req.getKeyId(), req.getStatus() != null && req.getStatus() == 1 ? 1 : 0);
        invalidateCredential(key); // 禁用即时生效
        return postState(key.getId());
    }
    /** 删除密钥：立即失效并清理凭据缓存。 */
    public DeletedRes deleteKey(IdReq req) {
        return guard("deleteKey", () -> doDeleteKey(req));
    }

    private DeletedRes doDeleteKey(IdReq req) {
        ApiKey key = apiKeyRepository.requireById(req.getId());
        apiKeyRepository.deleteById(req.getId());
        invalidateCredential(key);
        return new DeletedRes(key.getId(), "api_key");
    }

    // ---- 内部 ----

    private Route requireEnabledRoute(Long routeId) {
        Route r = routeRepository.requireById(routeId);
        if (!r.isEnabled()) {
            throw new ZoneBusinessException(GatewayBizError.ROUTE_NOT_FOUND, "route not found or disabled: " + routeId);
        }
        return r;
    }

    @Override
    public com.zone.llmgateway.service.response.AppApprovalPolicyRes setApprovalPolicy(AppApprovalPolicyReq req) {
        return guard("setApprovalPolicy", () -> {
            App app = appRepository.requireById(req.getAppId());
            assertAppScope(app.getId());
            int keyIssue = req.getKeyIssue() == null
                    ? (app.getApprovalKeyIssue() == null ? 0 : app.getApprovalKeyIssue())
                    : (req.getKeyIssue() ? 1 : 0);
            int quota = req.getQuotaIncrease() == null
                    ? (app.getApprovalQuotaIncrease() == null ? 0 : app.getApprovalQuotaIncrease())
                    : (req.getQuotaIncrease() ? 1 : 0);
            appRepository.setApprovalPolicy(app.getId(), keyIssue, quota);
            return new com.zone.llmgateway.service.response.AppApprovalPolicyRes(app.getId(), keyIssue == 1, quota == 1);
        });
    }

    @Override
    public ApiKeyRes setKeyLimit(KeyLimitReq req) {
        return guard("setKeyLimit", () -> doSetKeyLimit(req));
    }

    private ApiKeyRes doSetKeyLimit(KeyLimitReq req) {
        ApiKey k = apiKeyRepository.requireById(req.getId());
        assertAppScope(k.getAppId());
        requireLimitsValid(req.getQpmLimit(), req.getConcurrencyLimit(), req.getDailyTokenQuota());
        apiKeyRepository.setLimits(req.getId(), req.getQpmLimit(), req.getConcurrencyLimit(), req.getDailyTokenQuota());
        return postState(req.getId());
    }

    /** 限额边界防御（web @Valid 之外的 service 兜底，null=不设限合法）：值须 ≥1。 */
    private static void requireLimitsValid(Integer qpm, Integer conc, Long daily) {
        if ((qpm != null && qpm < 1) || (conc != null && conc < 1) || (daily != null && daily < 1)) {
            throw new ZoneBusinessException(GatewayBizError.KEY_LIMIT_INVALID, "密钥限额须为正数或置空（不设限）");
        }
    }

    private long currentMemberId() {
        ActorContext actor = ActorContextHolder.current();
        return actor == null ? 0L : actor.memberId();
    }

    /** 密钥后置状态（含路由别名回显），供写端点返回刷新行。 */
    private ApiKeyRes postState(Long keyId) {
        ApiKey fresh = apiKeyRepository.requireById(keyId);
        Route boundRoute = fresh.getRouteId() == null ? null : routeRepository.requireById(fresh.getRouteId());
        return apiKeyConverter.toRes(fresh, boundRoute);
    }

    /**
     * 领域实体归属人规则翻译：实体保持框架无关，IllegalStateException 在此定码（BIZ-4001）。
     */
    private void requireOwnerValid(String owner) {
        try {
            ApiKey.assertOwnerValid(owner);
        } catch (IllegalStateException e) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, e.getMessage());
        }
    }

    /**
     * 禁用/删除密钥后显式失效凭据缓存（配合 500ms TTL 双保险）。
     */
    private void invalidateCredential(ApiKey key) {
        credentialGateway.invalidate(key.getKeyHash());
    }

    private void invalidateConfig() {
        events.publishEvent(new com.zone.llmgateway.domain.event.ConfigInvalidated());
    }

    /**
     * 按本页引用的路由 id 批量解析名单（应用默认路由/密钥绑定路由回显），消除全量取一页的 500 条隐性上限。
     */
    /** 团队归属落定：teamId 提供则校验存在（BIZ-4004），缺省回退默认团队（无默认团队则保持 NULL）。 */
    private void applyTeamBinding(App app, Long teamId) {
        if (teamId != null) {
            requireTeam(teamId);
            app.setTeamId(teamId);
            return;
        }
        Team defaultTeam = teamRepository.findByCode("default");
        app.setTeamId(defaultTeam == null ? null : defaultTeam.getId());
    }

    /** 团队范围守卫：系统路径（无 actor，如启动种子）旁路；团队管理员限管辖团队；其余越权 FORBIDDEN。 */
    private void assertScope(Long teamId) {
        ActorContext actor = ActorContextHolder.current();
        if (actor == null || actor.inScope(teamId)) {
            return;
        }
        throw new ZoneBusinessException(BusinessError.FORBIDDEN, "无权限操作该团队资源");
    }

    /** 按应用 id 解析团队并校验范围（无 actor=系统路径放行；appId null=存量异常行防御放行）。 */
    private void assertAppScope(Long appId) {
        ActorContext actor = ActorContextHolder.current();
        if (actor == null || appId == null) {
            return;
        }
        App app = appRepository.requireById(appId);
        if (actor.inScope(app.getTeamId())) {
            return;
        }
        throw new ZoneBusinessException(BusinessError.FORBIDDEN, "无权限操作该团队资源");
    }

    /** 页内成员批量解析（research D10）。 */
    private Map<Long, Member> memberNameMap(List<Long> memberIds) {
        List<Long> distinct = memberIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        Map<Long, Member> map = new HashMap<>();
        for (Member m : memberRepository.findByIds(distinct)) {
            map.put(m.getId(), m);
        }
        return map;
    }

    private void requireTeam(Long teamId) {
        if (teamRepository.findById(teamId) == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "团队不存在: " + teamId);
        }
    }

    /** 单团队名解析（写路径返回体富化；id 为 null 或团队缺失均返回 null）。 */
    private String teamNameOf(Long teamId) {
        if (teamId == null) {
            return null;
        }
        Team t = teamRepository.findById(teamId);
        return t == null ? null : t.getName();
    }

    /** 页内团队名批量解析（research D10：按 id 批查，无全表拉取）。 */
    private Map<Long, String> teamNameMap(List<Long> teamIds) {
        List<Long> distinct = teamIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (Team t : teamRepository.findByIds(distinct)) {
            names.put(t.getId(), t.getName());
        }
        return names;
    }

    private Map<Long, Route> routeNameMap(List<Long> referencedIds) {
        List<Long> ids = referencedIds == null ? List.of()
                : referencedIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, Route> routeById = new HashMap<>();
        for (Route r : routeRepository.findByIds(ids)) {
            routeById.put(r.getId(), r);
        }
        return routeById;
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

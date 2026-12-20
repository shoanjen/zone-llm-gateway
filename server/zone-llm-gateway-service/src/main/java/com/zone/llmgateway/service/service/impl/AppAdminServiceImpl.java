package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.common.util.ApiKeyManager;
import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.gateway.CredentialGateway;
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
    private final CredentialGateway credentialGateway;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactionTemplate;
    private final AppConverter appConverter;
    private final ApiKeyConverter apiKeyConverter;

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
        List<ApiKeyRes> records = new ArrayList<>();
        for (ApiKey k : result.records()) {
            Route boundRoute = k.getRouteId() == null ? null : routeById.get(k.getRouteId());
            records.add(apiKeyConverter.toRes(k, boundRoute));
        }
        return new PageRes<>(records, result.total());
    }

    /**
     * 签发密钥：明文仅本次返回；归属人/路由覆盖按实体规则校验。
     */
    public KeyIssuedRes issueKey(KeyIssueReq req) {
        return guard("issueKey", () -> doIssueKey(req));
    }

    private KeyIssuedRes doIssueKey(KeyIssueReq req) {
        appRepository.requireById(req.getAppId());
        String owner = req.getOwner();
        Long routeId = req.getRouteId();
        requireOwnerValid(owner);
        String plaintext = ApiKeyManager.generate();
        ApiKey key = new ApiKey();
        key.setAppId(req.getAppId());
        key.setName(ApiKey.normalizeName(req.getName()));
        if (owner != null) {
            key.setOwner(owner.trim());
        }
        key.setSalt(ApiKeyManager.newSalt());
        key.setKeyHash(ApiKeyManager.hash(key.getSalt(), plaintext));
        key.setKeyPrefix(plaintext.substring(0, 12) + plaintext.substring(plaintext.length() - 4));
        key.setStatus(1);
        key.setExpireAt(req.getExpireAt());
        if (routeId != null) {
            requireEnabledRoute(routeId);
            key.setRouteId(routeId);
        }
        key.setCreatedBy("admin");
        key.setCreatedAt(LocalDateTime.now());
        apiKeyRepository.save(key);
        return apiKeyConverter.issued(key, plaintext); // plaintext 仅本次返回
    }
    /** 设置密钥级路由覆盖（三层解析 KEY 级； */
    public ApiKeyRes setKeyRoute(KeyRouteReq req) {
        return guard("setKeyRoute", () -> doSetKeyRoute(req));
    }

    private ApiKeyRes doSetKeyRoute(KeyRouteReq req) {
        ApiKey key = apiKeyRepository.requireById(req.getKeyId());
        if (req.getRouteId() != null) {
            requireEnabledRoute(req.getRouteId());
        }
        apiKeyRepository.setRouteOverride(req.getKeyId(), req.getRouteId());
        invalidateCredential(key);
        invalidateConfig();
        return postState(key.getId());
    }
    /** 补录密钥归属人：仅 owner 为空的密钥生效（防 Key 借用）。 */
    public ApiKeyRes setKeyOwner(KeyOwnerReq req) {
        return guard("setKeyOwner", () -> doSetKeyOwner(req));
    }

    private ApiKeyRes doSetKeyOwner(KeyOwnerReq req) {
        String owner = req.getOwner();
        ApiKey key = apiKeyRepository.requireById(req.getKeyId());
        if (key.hasOwner()) {
            throw new ZoneBusinessException(BusinessError.DATA_CONFLICT,
                    "归属人已设置，不可修改（轮换归属请签发新 Key 并禁用旧 Key）");
        }
        if (owner == null || owner.isBlank()) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "owner 必填");
        }
        requireOwnerValid(owner.trim());
        apiKeyRepository.backfillOwner(req.getKeyId(), owner.trim());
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

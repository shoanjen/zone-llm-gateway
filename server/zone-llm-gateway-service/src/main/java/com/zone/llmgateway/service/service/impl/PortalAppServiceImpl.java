package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.ModelRepository;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.RouteRepository;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.converter.ApiKeyConverter;
import com.zone.llmgateway.service.request.KeyIssueReq;
import com.zone.llmgateway.service.request.PortalScope;
import com.zone.llmgateway.service.response.ApiKeyRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.KeyIssuedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.PortalModelRes;
import com.zone.llmgateway.service.response.PortalOverviewRes;
import com.zone.llmgateway.service.response.PortalProjectRes;
import com.zone.llmgateway.service.service.PortalAppService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 自助门户用例实现（US5）：可见性=本人归属 ∪ 本人所属团队项目；越权一律 FORBIDDEN（BIZ-4003）。
 * 签发 owner 强制=本人（FR-023）；模型目录与数据面 /v1/models 同源（启用路由，FR-026）。
 * 用量数字随批 3 团队维度报表接入，本批 overview 呈现配额基线。
 */
@Service
public class PortalAppServiceImpl implements PortalAppService {

    private final ApiKeyRepository apiKeyRepository;
    private final AppRepository appRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamRepository teamRepository;
    private final RouteRepository routeRepository;
    private final ModelRepository modelRepository;
    private final MemberRepository memberRepository;
    private final ApiKeyConverter apiKeyConverter;
    private final com.zone.llmgateway.domain.repository.UsageStatRepository usageStatRepository;
    private final com.zone.llmgateway.service.manager.KeyIssuer keyIssuer;
    private final com.zone.llmgateway.service.service.ApprovalService approvalService;

    public PortalAppServiceImpl(ApiKeyRepository apiKeyRepository, AppRepository appRepository,
                                TeamMemberRepository teamMemberRepository, TeamRepository teamRepository,
                                RouteRepository routeRepository, ModelRepository modelRepository,
                                MemberRepository memberRepository, ApiKeyConverter apiKeyConverter,
                                com.zone.llmgateway.domain.repository.UsageStatRepository usageStatRepository,
                                com.zone.llmgateway.service.manager.KeyIssuer keyIssuer,
                                com.zone.llmgateway.service.service.ApprovalService approvalService) {
        this.apiKeyRepository = apiKeyRepository;
        this.appRepository = appRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamRepository = teamRepository;
        this.routeRepository = routeRepository;
        this.modelRepository = modelRepository;
        this.memberRepository = memberRepository;
        this.apiKeyConverter = apiKeyConverter;
        this.usageStatRepository = usageStatRepository;
        this.keyIssuer = keyIssuer;
        this.approvalService = approvalService;
    }

    @Override
    public PortalOverviewRes overview(PortalScope scope) {
        return guard("overview", () -> {
            long keyCount = apiKeyRepository.pageForPortal(
                    new ApiKeyRepository.PortalQuery(scope.memberId(), scope.teamIds(), 1, 1, null)).total();
            List<App> projects = appRepository.listEnabledByTeamIds(scope.teamIds());
            Map<Long, String> teamNames = teamNameMap();
            List<PortalOverviewRes.ProjectQuota> rows = projects.stream()
                    .map(a -> new PortalOverviewRes.ProjectQuota(a.getId(), a.getName(),
                            a.getDailyTokenQuota(), a.getMonthlyTokenQuota()))
                    .toList();
            java.time.LocalDate monthStart = java.time.LocalDate.now().withDayOfMonth(1);
            var mine = usageStatRepository.listByOwner(scope.memberId(), monthStart, java.time.LocalDate.now());
            var myUsage = new PortalOverviewRes.MyUsage(
                    mine.stream().mapToLong(r -> r.getRequestCount() == null ? 0 : r.getRequestCount()).sum(),
                    mine.stream().mapToLong(r -> r.getTotalTokens() == null ? 0 : r.getTotalTokens()).sum(),
                    mine.stream().map(r -> r.getCost() == null ? java.math.BigDecimal.ZERO : r.getCost())
                            .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
            return new PortalOverviewRes(keyCount, rows, myUsage);
        });
    }

    @Override
    public PageRes<com.zone.llmgateway.service.response.ApprovalRowRes> myApprovals(PortalScope scope, long page, long size) {
        return guard("myApprovals", () -> {
            var p = approvalService.pageMine(scope.memberId(), page, size);
            return new PageRes<>(p.records(), p.total());
        });
    }

    @Override
    public com.zone.llmgateway.service.response.ApprovalRowRes cancelApproval(PortalScope scope, com.zone.llmgateway.service.request.ApprovalActReq req) {
        return guard("cancelApproval", () -> approvalService.cancel(req, scope.memberId()));
    }

    @Override
    public com.zone.llmgateway.service.response.KeyIssuedRes claimApproval(PortalScope scope, com.zone.llmgateway.service.request.ApprovalActReq req) {
        return guard("claimApproval", () -> approvalService.claim(req, scope.memberId()));
    }

    @Override
    public PageRes<ApiKeyRes> keysPage(PortalScope scope, int page, int size, String keyword) {
        return guard("keysPage", () -> {
            PageResult<ApiKey> result = apiKeyRepository.pageForPortal(
                    new ApiKeyRepository.PortalQuery(scope.memberId(), scope.teamIds(), page, size, keyword));
            Map<Long, Route> routeById = routeNameMap(
                    result.records().stream().map(ApiKey::getRouteId).toList());
            Map<Long, App> appById = appMap(result.records().stream().map(ApiKey::getAppId).toList());
            Map<Long, Member> memberById = memberMap(result.records().stream().map(ApiKey::getOwnerMemberId).toList());
            List<ApiKeyRes> records = new ArrayList<>();
            for (ApiKey k : result.records()) {
                Route boundRoute = k.getRouteId() == null ? null : routeById.get(k.getRouteId());
                records.add(apiKeyConverter.toRes(k, boundRoute,
                        ownerDisplayOf(k, memberById), k.getCreatedBy()));
            }
            return new PageRes<>(records, result.total());
        });
    }

    @Override
    public com.zone.llmgateway.service.response.IssueOutcomeRes issueKey(PortalScope scope, KeyIssueReq req) {
        return guard("issueKey", () -> {
            App app = appRepository.requireById(req.getAppId());
            assertInScope(scope, app.getTeamId());
            if (app.requiresApprovalForKeyIssue()) {
                var row = approvalService.submitKeyIssue(req, scope.memberId());
                return new com.zone.llmgateway.service.response.IssueOutcomeRes("REQUEST", null, row.id(),
                        "已提交接入申请，待审批通过后在「我的申请」领取明文");
            }
            KeyIssuedRes issued = keyIssuer.issue(app.getId(), req.getName(), req.getOwner(), req.getRouteId(),
                    req.getExpireAt(), req.getQpmLimit(), req.getConcurrencyLimit(), req.getDailyTokenQuota(),
                    scope.memberId(), scope.memberId(), "portal:" + scope.memberId());
            return new com.zone.llmgateway.service.response.IssueOutcomeRes("ISSUED", issued, null, null);
        });
    }

    @Override
    public ApiKeyRes keyStatus(PortalScope scope, long keyId, int status) {
        return guard("keyStatus", () -> {
            ApiKey key = requireVisibleKey(scope, keyId);
            apiKeyRepository.setStatus(key.getId(), status == 1 ? 1 : 0);
            return apiKeyConverter.toRes(apiKeyRepository.requireById(key.getId()), null);
        });
    }

    @Override
    public DeletedRes keyDelete(PortalScope scope, long keyId) {
        return guard("keyDelete", () -> {
            ApiKey key = requireVisibleKey(scope, keyId);
            apiKeyRepository.deleteById(key.getId());
            return new DeletedRes(key.getId(), "apiKey");
        });
    }

    @Override
    public List<PortalModelRes> models() {
        return guard("models", () -> {
            PageResult<Route> routes = routeRepository.page(new PageQuery(1, 1000, null));
            List<PortalModelRes> rows = new ArrayList<>();
            for (Route r : routes.records()) {
                if (r.getStatus() == null || r.getStatus() != 1) {
                    continue;
                }
                List<com.zone.llmgateway.domain.entity.RouteTarget> targets = routeRepository.targetsOf(r.getId());
                Model model = targets.isEmpty() ? null
                        : modelRepository.findById(targets.get(0).getModelId()).orElse(null);
                rows.add(new PortalModelRes(r.getAlias(), r.getName(),
                        model == null || model.getCapability() == null ? "chat" : model.getCapability(),
                        model == null ? null : model.getContextLength()));
            }
            return rows;
        });
    }

    @Override
    public List<PortalProjectRes> projects(PortalScope scope) {
        return guard("projects", () -> {
            Map<Long, String> teamNames = teamNameMap();
            return appRepository.listEnabledByTeamIds(scope.teamIds()).stream()
                    .map(a -> new PortalProjectRes(a.getId(), a.getName(),
                            a.getTeamId() == null ? null : teamNames.get(a.getTeamId())))
                    .toList();
        });
    }

    // ===== 内部 =====

    /** 范围校验：项目团队须 ∈ 操作者团队集合（FR-024）。 */
    private void assertInScope(PortalScope scope, Long teamId) {
        if (teamId != null && new HashSet<>(scope.teamIds()).contains(teamId)) {
            return;
        }
        throw new ZoneBusinessException(BusinessError.FORBIDDEN, "项目不属于本人所属团队");
    }

    /** 门户可见密钥：本人归属或本团队项目下，否则越权。 */
    private ApiKey requireVisibleKey(PortalScope scope, long keyId) {
        ApiKey key = apiKeyRepository.requireById(keyId);
        if (key.getOwnerMemberId() != null && key.getOwnerMemberId() == scope.memberId()) {
            return key;
        }
        App app = key.getAppId() == null ? null : appRepository.findById(key.getAppId());
        if (app != null && app.getTeamId() != null && new HashSet<>(scope.teamIds()).contains(app.getTeamId())) {
            return key;
        }
        throw new ZoneBusinessException(BusinessError.FORBIDDEN, "无权限操作该密钥");
    }

    private Map<Long, String> teamNameMap() {
        Map<Long, String> names = new HashMap<>();
        for (Team t : teamRepository.findAll()) {
            names.put(t.getId(), t.getName());
        }
        return names;
    }

    private Map<Long, com.zone.llmgateway.domain.entity.Member> memberMap(List<Long> memberIds) {
        Map<Long, com.zone.llmgateway.domain.entity.Member> map = new HashMap<>();
        List<Long> distinct = memberIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return map;
        }
        for (com.zone.llmgateway.domain.entity.Member m : memberRepository.findByIds(distinct)) {
            map.put(m.getId(), m);
        }
        return map;
    }

    private Map<Long, App> appMap(List<Long> appIds) {
        Map<Long, App> map = new HashMap<>();
        List<Long> distinct = appIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return map;
        }
        for (App a : appRepository.findByIds(distinct)) {
            map.put(a.getId(), a);
        }
        return map;
    }

    private Map<Long, Model> modelMap(List<Long> modelIds) {
        Map<Long, Model> map = new HashMap<>();
        List<Long> distinct = modelIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return map;
        }
        for (Long id : distinct) {
            modelRepository.findById(id).ifPresent(m -> map.put(m.getId(), m));
        }
        return map;
    }

    private Map<Long, Route> routeNameMap(List<Long> routeIds) {
        Map<Long, Route> map = new HashMap<>();
        List<Long> distinct = routeIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return map;
        }
        for (Route r : routeRepository.findByIds(distinct)) {
            map.put(r.getId(), r);
        }
        return map;
    }

    /** 归属展示：成员名优先 → 存量 owner 文本 → null。 */
    private String ownerDisplayOf(ApiKey k, Map<Long, Member> memberById) {
        if (k.getOwnerMemberId() == null) {
            return k.getOwner() == null || k.getOwner().isBlank() ? null : k.getOwner();
        }
        Member m = memberById.get(k.getOwnerMemberId());
        return m == null ? null : m.getName();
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

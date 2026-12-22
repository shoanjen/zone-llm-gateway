package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.util.ApiKeyManager;
import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Channel;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.ChannelRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.QuotaUsageRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.domain.repository.UsageStatRepository;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.service.request.AllocationReq;
import com.zone.llmgateway.service.request.KeyStatsPageReq;
import com.zone.llmgateway.service.request.MemberStatsReq;
import com.zone.middleware.common.error.BusinessError;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import com.zone.llmgateway.service.request.RangeReq;
import com.zone.llmgateway.service.request.TrendReq;
import com.zone.llmgateway.service.response.*;
import com.zone.llmgateway.service.service.StatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 统计报表（FR-11 / FR-24 / spec admin-api R6）：总览/趋势/分布/成本；CSV 导出归 web。
 */
@Service
@RequiredArgsConstructor
public class StatsServiceImpl implements StatsService {

    /** 未归因桶在团队维度视图的标签（行内 appId 缺失防御时出现；正常日账 appId 恒有值） */
    public static final String UNATTRIBUTED_LABEL = "未归因";

    private final UsageStatRepository usageStatRepository;
    private final QuotaUsageRepository quotaUsageRepository;
    private final AppRepository appRepository;
    private final TeamRepository teamRepository;
    private final MemberRepository memberRepository;
    private final ApiKeyRepository apiKeyRepository;
    private final ChannelRepository channelRepository;

    private static LocalDateTime rangeStart(String from) {
        return (from == null ? LocalDate.now().minusDays(6) : parseDate(from, "from")).atStartOfDay();
    }

    private static LocalDateTime rangeEnd(String to) {
        return (to == null ? LocalDate.now() : parseDate(to, "to")).plusDays(1).atStartOfDay();
    }

    private static int nvl(Integer v) {
        return v == null ? 0 : v;
    }

    private static long nvlL(Long v) {
        return v == null ? 0L : v;
    }

    /**
     * 各应用实时配额进度（design §9 / FR-15，读 Redis 真源）。
     */
    public List<QuotaAppRes> quotaUsage() {
        return guard("quotaUsage", () -> doQuotaUsage());
    }

    private List<QuotaAppRes> doQuotaUsage() {
        List<QuotaAppRes> out = new ArrayList<>();
        for (App app : appRepository.findAll()) {
            out.add(new QuotaAppRes(app.getId(),
                    quotaUsageRepository.usedOf(app.getId(), QuotaUsageRepository.PERIOD_TYPE_DAY),
                    quotaUsageRepository.usedOf(app.getId(), QuotaUsageRepository.PERIOD_TYPE_MON)));
        }
        return out;
    }
    /** 今日总览：调用量/成功率/tokens/成本四项当日汇总。 */
    public StatsOverviewRes overview() {
        return guard("overview", () -> doOverview());
    }

    /**
     * 今日总览：数据源改为聚合表当日行
     * （事件流实时 upsert，不再全量扫描明细——明细表已退役，检索归平台）。
     */
    private StatsOverviewRes doOverview() {
        LocalDate today = LocalDate.now();
        List<UsageStatDay> rows = usageStatRepository.listByDateRange(today, today);
        long total = rows.stream().mapToInt(UsageStatDay::getRequestCount).sum();
        long success = rows.stream().mapToInt(UsageStatDay::getSuccessCount).sum();
        long tokens = rows.stream().mapToLong(UsageStatDay::getTotalTokens).sum();
        BigDecimal cost = rows.stream()
                .map(r -> r.getCost() == null ? BigDecimal.ZERO : r.getCost())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new StatsOverviewRes(total, success, tokens, cost);
    }
    /** 调用趋势：近 N 日按日聚合的调用量/tokens/成本/错误数。 */
    public List<TrendPointRes> trend(TrendReq req) {
        return guard("trend", () -> doTrend(req));
    }

    private List<TrendPointRes> doTrend(TrendReq req) {
        LocalDate since = LocalDate.now().minusDays(Math.max(req.getDays(), 1) - 1L);
        List<UsageStatDay> rows = usageStatRepository.listByDateRange(since, LocalDate.now());
        Map<LocalDate, List<UsageStatDay>> byDate = rows.stream()
                .collect(Collectors.groupingBy(UsageStatDay::getStatDate));
        List<TrendPointRes> out = new ArrayList<>();
        for (LocalDate d = since; !d.isAfter(LocalDate.now()); d = d.plusDays(1)) {
            List<UsageStatDay> dayRows = byDate.getOrDefault(d, List.of());
            out.add(new TrendPointRes(d.toString(),
                    dayRows.stream().mapToInt(UsageStatDay::getRequestCount).sum(),
                    dayRows.stream().mapToLong(UsageStatDay::getTotalTokens).sum(),
                    dayRows.stream().map(UsageStatDay::getCost).reduce(BigDecimal.ZERO, BigDecimal::add),
                    dayRows.stream().mapToLong(r -> nvl(r.getRequestCount()) - nvl(r.getSuccessCount())).sum()));
        }
        return out;
    }
    /** 按应用分组统计：区间内调用量/成功率/tokens/成本。 */
    public List<GroupRowRes> byApp(RangeReq req) {
        return guard("byApp", () -> doByApp(req));
    }

    private List<GroupRowRes> doByApp(RangeReq req) {
        return groupStats(rangeStart(req.getFrom()), rangeEnd(req.getTo()), UsageStatDay::getAppId, "app");
    }
    /** 按模型（路由别名）分组统计：区间内调用量/成功率/tokens/成本。 */
    public List<GroupRowRes> byModel(RangeReq req) {
        return guard("byModel", () -> doByModel(req));
    }

    private List<GroupRowRes> doByModel(RangeReq req) {
        return groupStats(rangeStart(req.getFrom()), rangeEnd(req.getTo()), UsageStatDay::getAlias, null);
    }
    /** 按渠道分组统计：区间内调用量/成功率/tokens/成本；没有渠道的失败行（记 0）不属于任何渠道，不在此分组。 */
    public List<GroupRowRes> byChannel(RangeReq req) {
        return guard("byChannel", () -> doByChannel(req));
    }

    private List<GroupRowRes> doByChannel(RangeReq req) {
        return groupStats(rangeStart(req.getFrom()), rangeEnd(req.getTo()),
                r -> r.getChannelId() == null || r.getChannelId() == 0L ? null : r.getChannelId(), "channel");
    }
    /** 成本核算：按渠道×日期的成本分组（单价取计量事件时刻快照，调价不追溯）。 */
    public GroupedRes cost(RangeReq req) {
        return guard("cost", () -> doCost(req));
    }

    private GroupedRes doCost(RangeReq req) {
        List<GroupRowRes> rows = groupStats(
                (req.getFrom() == null ? LocalDate.now().withDayOfMonth(1) : parseDate(req.getFrom(), "from")).atStartOfDay(),
                rangeEnd(req.getTo()), UsageStatDay::getAppId, "app");
        BigDecimal total = rows.stream().map(GroupRowRes::cost).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new GroupedRes(total, rows);
    }

    /**
     * 成本 CSV 导出：BOM + 表头 + 行（格式化归应用层，web 只做响应写出）。
     */
    public String exportCostCsv(RangeReq req) {
        return guard("exportCostCsv", () -> doExportCostCsv(req));
    }

    private String doExportCostCsv(RangeReq req) {
        StringBuilder csv = new StringBuilder();
        csv.append('\ufeff');
        csv.append("app_id,requests,success,prompt_tokens,completion_tokens,total_tokens,cost\n");
        for (GroupRowRes r : costRows(req)) {
            csv.append(String.format("%s,%s,%s,%s,%s,%s,%s\n",
                    r.key(), r.requests(), r.success(),
                    r.promptTokens(), r.completionTokens(), r.tokens(), r.cost()));
        }
        return csv.toString();
    }

    /**
     * 按应用分组成本行（月初起默认）。
     */
    private List<GroupRowRes> costRows(RangeReq req) {
        return groupStats(
                (req.getFrom() == null ? LocalDate.now().withDayOfMonth(1) : parseDate(req.getFrom(), "from")).atStartOfDay(),
                rangeEnd(req.getTo()), UsageStatDay::getAppId, "app");
    }

    /**
     * 分组统计。名称替换按维度分发（批 3a US5/D8）：
     * app 维度→应用名；channel 维度→渠道自身名（重名回退 name(code)）；其余维度原样输出，杜绝跨实体同 id 错换。
     */
    private List<GroupRowRes> groupStats(LocalDateTime start, LocalDateTime end,
                                         java.util.function.Function<UsageStatDay, Object> keyFn, String nameDim) {
        List<UsageStatDay> rows = usageStatRepository.listByDateRange(start.toLocalDate(), end.toLocalDate());
        Map<Object, List<UsageStatDay>> grouped = rows.stream()
                .filter(r -> keyFn.apply(r) != null)
                .collect(Collectors.groupingBy(keyFn));
        Map<Long, String> displayNames = new HashMap<>();
        if ("app".equals(nameDim)) {
            for (App a : appRepository.findAll()) {
                displayNames.put(a.getId(), a.getName());
            }
        } else if ("channel".equals(nameDim)) {
            Map<String, Long> codeDup = new HashMap<>();
            List<Channel> all = channelRepository.findAll();
            for (Channel c : all) {
                codeDup.merge(c.getCode() == null ? "" : c.getCode(), 1L, Long::sum);
            }
            for (Channel c : all) {
                boolean dup = c.getCode() != null && codeDup.getOrDefault(c.getCode(), 0L) > 1;
                displayNames.put(c.getId(), dup ? c.getName() + "(" + c.getCode() + ")" : c.getName());
            }
        }
        List<GroupRowRes> out = new ArrayList<>();
        for (var e : grouped.entrySet()) {
            List<UsageStatDay> g = e.getValue();
            Object key = e.getKey();
            out.add(new GroupRowRes(
                    key instanceof Long && displayNames.containsKey(key) ? displayNames.get(key) : key,
                    g.stream().mapToInt(r -> nvl(r.getRequestCount())).sum(),
                    g.stream().mapToInt(r -> nvl(r.getSuccessCount())).sum(),
                    g.stream().mapToLong(r -> nvlL(r.getPromptTokens())).sum(),
                    g.stream().mapToLong(r -> nvlL(r.getCompletionTokens())).sum(),
                    g.stream().mapToLong(r -> nvlL(r.getTotalTokens())).sum(),
                    g.stream().map(r -> r.getCost() == null ? BigDecimal.ZERO : r.getCost())
                            .reduce(BigDecimal.ZERO, BigDecimal::add),
                    g.stream().filter(r -> r.getLatencyAvgMs() != null)
                            .mapToInt(UsageStatDay::getLatencyAvgMs).average().orElse(0)));
        }
        return out;
    }

    /** 解析边界定码：日期格式非法 → BIZ-4001（禁 DateTimeParseException 落 SYS-9999）。 */
    private static LocalDate parseDate(String value, String field) {
        try {
            return LocalDate.parse(value);
        } catch (Exception e) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, field + " 须为 yyyy-MM-dd: " + value);
        }
    }

    /**
     * 成本分摊视图（批 3a US2）。
     */
    public AllocationRes allocation(AllocationReq req) {
        return guard("allocation", () -> doAllocation(req));
    }

    private AllocationRes doAllocation(AllocationReq req) {
        // 边界定码：GET 导出等 @Valid 不覆盖路径同样拒绝（禁 switch null NPE 落 SYS-9999）
        if (req.getGroupBy() == null || !req.getGroupBy().matches("TEAM|APP|MEMBER")) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "groupBy 须为 TEAM/APP/MEMBER: " + req.getGroupBy());
        }
        LocalDate[] range = rangeDates(req.getFrom(), req.getTo());
        List<UsageStatDay> rows = scopedRows(range[0], range[1]);
        boolean bucketVisible = platformView();
        List<UsageStatDay> attributed = rows.stream()
                .filter(r -> r.getOwnerMemberId() != null && r.getOwnerMemberId() > 0).toList();
        List<UsageStatDay> unattr = rows.stream()
                .filter(r -> r.getOwnerMemberId() == null || r.getOwnerMemberId() <= 0).toList();
        BigDecimal total = rows.stream().map(StatsServiceImpl::rowCost).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<AllocationRowRes> out = new ArrayList<>(groupedRows(req.getGroupBy(), attributed, total));
        out.sort((a, b) -> b.cost().compareTo(a.cost()));
        AllocationRowRes bucket = bucketVisible && !unattr.isEmpty()
                ? new AllocationRowRes(null, UNATTRIBUTED_LABEL, null,
                        countOf(unattr), successOf(unattr), tokensOf(unattr), sumCostOf(unattr), ratio(sumCostOf(unattr), total))
                : null;
        AllocationRowRes totalRow = new AllocationRowRes(null, "合计", null,
                countOf(rows), successOf(rows), tokensOf(rows), total,
                total.compareTo(BigDecimal.ZERO) > 0 ? BigDecimal.ONE : BigDecimal.ZERO);
        return new AllocationRes(out, bucket, totalRow);
    }

    /**
     * 分摊 CSV 导出（批 3a US2）：行集与页面完全一致（US2 场景 2）。
     */
    public String exportAllocationCsv(AllocationReq req) {
        return guard("exportAllocationCsv", () -> doExportAllocationCsv(req));
    }

    private String doExportAllocationCsv(AllocationReq req) {
        AllocationRes view = doAllocation(req);
        StringBuilder csv = new StringBuilder();
        csv.append('\ufeff');
        csv.append("target_id,target_name,parent_name,requests,success,total_tokens,cost,ratio\n");
        java.util.function.Consumer<AllocationRowRes> line = r -> csv.append(String.format("%s,%s,%s,%s,%s,%s,%s,%s\n",
                r.targetId() == null ? "" : r.targetId(), r.targetName(),
                r.parentName() == null ? "" : r.parentName(),
                r.requestCount(), r.successCount(), r.totalTokens(),
                r.cost().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(), r.ratio()));
        view.rows().forEach(line);
        if (view.unattributed() != null) {
            line.accept(view.unattributed());
        }
        line.accept(view.total());
        return csv.toString();
    }

    /** 按分组维度聚合归属行（TEAM=应用现属团队 / APP=项目 / MEMBER=归属快照）。 */
    private List<AllocationRowRes> groupedRows(String groupBy, List<UsageStatDay> rows, BigDecimal total) {
        Map<Long, Long> appTeam = new HashMap<>();
        Map<Long, App> appById = new HashMap<>();
        for (App a : appRepository.findAll()) {
            appTeam.put(a.getId(), a.getTeamId());
            appById.put(a.getId(), a);
        }
        Map<Long, String> teamNames = new HashMap<>();
        for (Team t : teamRepository.findAll()) {
            teamNames.put(t.getId(), t.getName());
        }
        Map<Long, String> memberNames = new HashMap<>();
        List<Long> ownerIds = rows.stream().map(UsageStatDay::getOwnerMemberId).distinct().toList();
        for (Member m : memberRepository.findByIds(ownerIds)) {
            memberNames.put(m.getId(), m.getName());
        }
        Map<Object, List<UsageStatDay>> grouped = switch (groupBy) {
            case "APP" -> rows.stream().collect(Collectors.groupingBy(UsageStatDay::getAppId));
            case "MEMBER" -> rows.stream().collect(Collectors.groupingBy(UsageStatDay::getOwnerMemberId));
            default -> rows.stream().collect(Collectors.groupingBy(r -> appTeam.getOrDefault(r.getAppId(), 0L)));
        };
        List<AllocationRowRes> out = new ArrayList<>();
        for (var e : grouped.entrySet()) {
            Long id = ((Number) e.getKey()).longValue();
            String name;
            String parent = null;
            switch (groupBy) {
                case "APP" -> {
                    App a = appById.get(id);
                    name = a == null ? "已删除项目 #" + id : a.getName();
                    parent = a == null || a.getTeamId() == null ? null : teamNames.get(a.getTeamId());
                }
                case "MEMBER" -> name = memberNames.getOrDefault(id, "成员#" + id);
                default -> name = id == 0L ? "未分团队" : teamNames.getOrDefault(id, "未知团队 #" + id);
            }
            List<UsageStatDay> g = e.getValue();
            out.add(new AllocationRowRes(id,
                    name, parent, countOf(g), successOf(g), tokensOf(g), sumCostOf(g), ratio(sumCostOf(g), total)));
        }
        return out;
    }

    /** 平台视角（未归因明细行可见）：无 actor（系统路径）/平台管理员/只读。 */
    private boolean platformView() {
        ActorContext actor = ActorContextHolder.current();
        return actor == null || actor.isPlatformAdmin()
                || ActorContext.MemberRoles.READ_ONLY.equals(actor.globalRole());
    }

    private static BigDecimal rowCost(UsageStatDay r) {
        return r.getCost() == null ? BigDecimal.ZERO : r.getCost();
    }

    private static long countOf(List<UsageStatDay> g) {
        return g.stream().mapToLong(r -> nvl(r.getRequestCount())).sum();
    }

    private static long successOf(List<UsageStatDay> g) {
        return g.stream().mapToLong(r -> nvl(r.getSuccessCount())).sum();
    }

    private static long tokensOf(List<UsageStatDay> g) {
        return g.stream().mapToLong(r -> nvlL(r.getTotalTokens())).sum();
    }

    private static BigDecimal sumCostOf(List<UsageStatDay> g) {
        return g.stream().map(StatsServiceImpl::rowCost).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * 按团队分组统计（批 3a US1）。
     */
    public List<GroupRowRes> byTeam(RangeReq req) {
        return guard("byTeam", () -> doByTeam(req));
    }

    private List<GroupRowRes> doByTeam(RangeReq req) {
        LocalDate[] range = rangeDates(req.getFrom(), req.getTo());
        List<UsageStatDay> rows = scopedRows(range[0], range[1]);
        Map<Long, Long> appTeam = new HashMap<>();
        for (App a : appRepository.findAll()) {
            appTeam.put(a.getId(), a.getTeamId());
        }
        Map<Long, String> teamNames = new HashMap<>();
        for (Team t : teamRepository.findAll()) {
            teamNames.put(t.getId(), t.getName());
        }
        Map<Object, List<UsageStatDay>> grouped = rows.stream()
                .collect(Collectors.groupingBy(r -> appTeam.get(r.getAppId()) == null ? 0L : appTeam.get(r.getAppId())));
        List<GroupRowRes> out = new ArrayList<>();
        for (var e : grouped.entrySet()) {
            Object key = ((Long) e.getKey()) == 0L ? UNATTRIBUTED_LABEL : teamNames.getOrDefault((Long) e.getKey(), "未知团队");
            out.add(sumRow(key, e.getValue()));
        }
        out.sort((a, b) -> b.cost().compareTo(a.cost()));
        return out;
    }

    /**
     * 按成员分组统计（批 3a US1）：owner 快照聚合；未归因（0）不出行。
     */
    public List<MemberUsageRowRes> byMember(MemberStatsReq req) {
        return guard("byMember", () -> doByMember(req));
    }

    private List<MemberUsageRowRes> doByMember(MemberStatsReq req) {
        LocalDate[] range = rangeDates(req.getFrom(), req.getTo());
        Map<Long, Long> appTeam = new HashMap<>();
        for (App a : appRepository.findAll()) {
            appTeam.put(a.getId(), a.getTeamId());
        }
        List<UsageStatDay> rows = scopedRows(range[0], range[1]).stream()
                .filter(r -> r.getOwnerMemberId() != null && r.getOwnerMemberId() > 0)
                .filter(r -> req.getTeamId() == null || req.getTeamId().equals(appTeam.get(r.getAppId())))
                .toList();
        Map<Long, List<UsageStatDay>> grouped = rows.stream()
                .collect(Collectors.groupingBy(UsageStatDay::getOwnerMemberId));
        Map<Long, String> names = memberRepository.findByIds(new ArrayList<>(grouped.keySet())).stream()
                .collect(Collectors.toMap(Member::getId, Member::getName, (a, b) -> a));
        BigDecimal total = rows.stream().map(r -> r.getCost() == null ? BigDecimal.ZERO : r.getCost())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        List<MemberUsageRowRes> out = new ArrayList<>();
        for (var e : grouped.entrySet()) {
            GroupRowRes g = sumRow(e.getKey(), e.getValue());
            out.add(new MemberUsageRowRes(e.getKey(),
                    names.getOrDefault(e.getKey(), "成员#" + e.getKey()),
                    g.requests(), g.success(), g.tokens(), g.cost(),
                    ratio(g.cost(), total)));
        }
        out.sort((a, b) -> b.cost().compareTo(a.cost()));
        return out;
    }

    /**
     * 按密钥明细分页（批 3a US1/US4）。
     */
    public PageRes<KeyUsageRowRes> byKey(KeyStatsPageReq req) {
        return guard("byKey", () -> doByKey(req));
    }

    private PageRes<KeyUsageRowRes> doByKey(KeyStatsPageReq req) {
        LocalDate[] range = rangeDates(req.getFrom(), req.getTo());
        Map<Long, String> appNames = new HashMap<>();
        for (App a : appRepository.findAll()) {
            appNames.put(a.getId(), a.getName());
        }
        List<UsageStatDay> rows = scopedRows(range[0], range[1]).stream()
                .filter(r -> r.getKeyId() != null && r.getKeyId() > 0)
                .filter(r -> req.getAppId() == null || req.getAppId().equals(r.getAppId()))
                .filter(r -> req.getMemberId() == null || req.getMemberId().equals(r.getOwnerMemberId()))
                .toList();
        Map<Long, List<UsageStatDay>> grouped = rows.stream()
                .collect(Collectors.groupingBy(UsageStatDay::getKeyId));
        List<Long> ordered = grouped.keySet().stream()
                .sorted((a, b) -> sumCost(grouped.get(b)).compareTo(sumCost(grouped.get(a))))
                .toList();
        long page = Math.max(req.getPage(), 1);
        long size = Math.min(Math.max(req.getSize(), 1), 200);
        List<Long> window = ordered.stream().skip((page - 1) * size).limit(size).toList();
        Map<Long, ApiKey> keyEntities = apiKeyRepository.findByIds(window).stream()
                .collect(Collectors.toMap(ApiKey::getId, k -> k, (a, b) -> a));
        Map<Long, String> memberNames = memberRepository.findByIds(window.stream()
                        .map(id -> firstOwner(grouped.get(id)))
                        .filter(java.util.Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(Member::getId, Member::getName, (a, b) -> a));
        List<KeyUsageRowRes> records = new ArrayList<>();
        for (Long keyId : window) {
            List<UsageStatDay> g = grouped.get(keyId);
            GroupRowRes agg = sumRow(keyId, g);
            ApiKey k = keyEntities.get(keyId);
            Long owner = firstOwner(g);
            long todayTokens = g.stream()
                    .filter(r -> LocalDate.now().equals(r.getStatDate()))
                    .mapToLong(r -> r.getTotalTokens() == null ? 0 : r.getTotalTokens()).sum();
            records.add(new KeyUsageRowRes(keyId,
                    k == null ? "已删除密钥 #" + keyId : k.getName(),
                    k == null || k.getKeyPrefix() == null || k.getKeyPrefix().length() < 13 ? null
                            : ApiKeyManager.displayOf(k.getKeyPrefix()),
                    owner, owner == null ? null : memberNames.get(owner),
                    g.get(0).getAppId(), appNames.get(g.get(0).getAppId()),
                    agg.requests(), agg.success(), agg.tokens(), agg.cost(),
                    k == null ? null : k.getQpmLimit(),
                    k == null ? null : k.getConcurrencyLimit(),
                    k == null ? null : k.getDailyTokenQuota(),
                    todayTokens,
                    k == null ? null : k.getStatus()));
        }
        return new PageRes<>(records, ordered.size());
    }

    /** 区间日期解析（缺省近 7 天，与既有趋势口径一致）。 */
    private LocalDate[] rangeDates(String from, String to) {
        return new LocalDate[]{
                (from == null ? LocalDate.now().minusDays(6) : parseDate(from, "from")),
                (to == null ? LocalDate.now() : parseDate(to, "to"))};
    }

    /** RBAC 范围过滤行集：平台管理员/只读全量；团队管理员限管辖团队应用；无 actor（系统路径）全量。 */
    private List<UsageStatDay> scopedRows(LocalDate start, LocalDate end) {
        List<UsageStatDay> rows = usageStatRepository.listByDateRange(start, end);
        ActorContext actor = ActorContextHolder.current();
        if (actor == null || actor.isPlatformAdmin()
                || ActorContext.MemberRoles.READ_ONLY.equals(actor.globalRole())) {
            return rows;
        }
        Set<Long> teamIds = new HashSet<>(actor.managedTeamIds() == null ? List.of() : actor.managedTeamIds());
        Set<Long> visibleApps = appRepository.findAll().stream()
                .filter(a -> a.getTeamId() != null && teamIds.contains(a.getTeamId()))
                .map(App::getId).collect(Collectors.toSet());
        return rows.stream().filter(r -> visibleApps.contains(r.getAppId())).toList();
    }

    /** 分组行汇总（与 groupStats 同字段口径）。 */
    private GroupRowRes sumRow(Object key, List<UsageStatDay> g) {
        return new GroupRowRes(key,
                g.stream().mapToInt(r -> nvl(r.getRequestCount())).sum(),
                g.stream().mapToInt(r -> nvl(r.getSuccessCount())).sum(),
                g.stream().mapToLong(r -> nvlL(r.getPromptTokens())).sum(),
                g.stream().mapToLong(r -> nvlL(r.getCompletionTokens())).sum(),
                g.stream().mapToLong(r -> nvlL(r.getTotalTokens())).sum(),
                g.stream().map(r -> r.getCost() == null ? BigDecimal.ZERO : r.getCost())
                        .reduce(BigDecimal.ZERO, BigDecimal::add),
                g.stream().filter(r -> r.getLatencyAvgMs() != null)
                        .mapToInt(UsageStatDay::getLatencyAvgMs).average().orElse(0));
    }

    private static BigDecimal sumCost(List<UsageStatDay> g) {
        return g.stream().map(r -> r.getCost() == null ? BigDecimal.ZERO : r.getCost())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static Long firstOwner(List<UsageStatDay> g) {
        return g.stream().map(UsageStatDay::getOwnerMemberId)
                .filter(o -> o != null && o > 0).findFirst().orElse(null);
    }

    private static BigDecimal ratio(BigDecimal part, BigDecimal total) {
        if (total == null || total.compareTo(BigDecimal.ZERO) <= 0 || part == null) {
            return BigDecimal.ZERO;
        }
        return part.divide(total, 4, java.math.RoundingMode.HALF_UP);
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

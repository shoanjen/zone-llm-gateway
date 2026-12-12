package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.QuotaUsageRepository;
import com.zone.llmgateway.domain.repository.UsageStatRepository;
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
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 统计报表（FR-11 / FR-24 / spec admin-api R6）：总览/趋势/分布/成本；CSV 导出归 web。
 */
@Service
@RequiredArgsConstructor
public class StatsServiceImpl implements StatsService {

    private final UsageStatRepository usageStatRepository;
    private final QuotaUsageRepository quotaUsageRepository;
    private final AppRepository appRepository;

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
        return groupStats(rangeStart(req.getFrom()), rangeEnd(req.getTo()), UsageStatDay::getAppId);
    }
    /** 按模型（路由别名）分组统计：区间内调用量/成功率/tokens/成本。 */
    public List<GroupRowRes> byModel(RangeReq req) {
        return guard("byModel", () -> doByModel(req));
    }

    private List<GroupRowRes> doByModel(RangeReq req) {
        return groupStats(rangeStart(req.getFrom()), rangeEnd(req.getTo()), UsageStatDay::getAlias);
    }
    /** 按渠道分组统计：区间内调用量/成功率/tokens/成本；没有渠道的失败行（记 0）不属于任何渠道，不在此分组。 */
    public List<GroupRowRes> byChannel(RangeReq req) {
        return guard("byChannel", () -> doByChannel(req));
    }

    private List<GroupRowRes> doByChannel(RangeReq req) {
        return groupStats(rangeStart(req.getFrom()), rangeEnd(req.getTo()),
                r -> r.getChannelId() == null || r.getChannelId() == 0L ? null : r.getChannelId());
    }
    /** 成本核算：按渠道×日期的成本分组（单价取计量事件时刻快照，调价不追溯）。 */
    public GroupedRes cost(RangeReq req) {
        return guard("cost", () -> doCost(req));
    }

    private GroupedRes doCost(RangeReq req) {
        List<GroupRowRes> rows = groupStats(
                (req.getFrom() == null ? LocalDate.now().withDayOfMonth(1) : parseDate(req.getFrom(), "from")).atStartOfDay(),
                rangeEnd(req.getTo()), UsageStatDay::getAppId);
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
                rangeEnd(req.getTo()), UsageStatDay::getAppId);
    }

    /**
     * 分组统计（应用维度输出可读名称）。
     */
    private List<GroupRowRes> groupStats(LocalDateTime start, LocalDateTime end,
                                         java.util.function.Function<UsageStatDay, Object> keyFn) {
        List<UsageStatDay> rows = usageStatRepository.listByDateRange(start.toLocalDate(), end.toLocalDate());
        Map<Object, List<UsageStatDay>> grouped = rows.stream()
                .filter(r -> keyFn.apply(r) != null)
                .collect(Collectors.groupingBy(keyFn));
        Map<Long, String> appNames = new HashMap<>();
        for (App a : appRepository.findAll()) {
            appNames.put(a.getId(), a.getName());
        }
        List<GroupRowRes> out = new ArrayList<>();
        for (var e : grouped.entrySet()) {
            List<UsageStatDay> g = e.getValue();
            Object key = e.getKey();
            out.add(new GroupRowRes(
                    key instanceof Long && appNames.containsKey(key) ? appNames.get(key) : key,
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

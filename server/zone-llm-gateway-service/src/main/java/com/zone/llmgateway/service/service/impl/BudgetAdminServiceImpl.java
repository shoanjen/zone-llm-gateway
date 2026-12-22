package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.gateway.UsageSnapshotQuery;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.domain.valueobject.BudgetState;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.service.request.BudgetPageReq;
import com.zone.llmgateway.service.request.BudgetSaveReq;
import com.zone.llmgateway.service.response.BudgetRowRes;
import com.zone.llmgateway.service.response.BudgetStatusSummaryRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.BudgetAdminService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 预算管控实现（批 3a US3/D3）：三态灯派生走日账快照原语；保存校验 BIZ-7008；
 * 落库后失效快照缓存（提高预算/关硬停最快下一请求恢复）；事务由仓储单语句天然原子。
 */
@Service
@RequiredArgsConstructor
public class BudgetAdminServiceImpl implements BudgetAdminService {

    /** 解限哨兵（前端传 -1，落库 null） */
    private static final BigDecimal CLEAR_SENTINEL = new BigDecimal("-1");

    private final AppRepository appRepository;
    private final TeamRepository teamRepository;
    private final UsageSnapshotQuery usageSnapshot;

    @Override
    public PageRes<BudgetRowRes> page(BudgetPageReq req) {
        return guard("page", () -> doPage(req));
    }

    private PageRes<BudgetRowRes> doPage(BudgetPageReq req) {
        List<BudgetRowRes> all = visibleBudgetedRows().stream()
                .filter(r -> req.getTargetType() == null || req.getTargetType().isBlank()
                        || req.getTargetType().equals(r.targetType()))
                .filter(r -> req.getKeyword() == null || req.getKeyword().isBlank()
                        || r.targetName().contains(req.getKeyword()))
                .sorted(Comparator.comparingInt((BudgetRowRes r) -> severity(r.status())).reversed()
                        .thenComparing(BudgetRowRes::monthUsed, Comparator.reverseOrder()))
                .toList();
        long page = Math.max(req.getPage(), 1);
        long size = Math.min(Math.max(req.getSize(), 1), 200);
        return new PageRes<>(all.stream().skip((page - 1) * size).limit(size).toList(), all.size());
    }

    @Override
    public BudgetRowRes save(BudgetSaveReq req) {
        return guard("save", () -> doSave(req));
    }

    private BudgetRowRes doSave(BudgetSaveReq req) {
        boolean team = UsageSnapshotQuery.TARGET_TEAM.equals(req.getTargetType());
        // 作用域校验（团队管理员限管辖团队，其余越权 BIZ-4003）
        Long ownerTeamId;
        BigDecimal currentLimit;
        int currentPct;
        boolean currentStop;
        String name;
        if (team) {
            Team t = teamRepository.findById(req.getTargetId());
            if (t == null) {
                throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "团队不存在: " + req.getTargetId());
            }
            ownerTeamId = t.getId();
            currentLimit = t.getBudgetLimit();
            currentPct = t.getBudgetAlertPct() == null ? 80 : t.getBudgetAlertPct();
            currentStop = t.isBudgetHardStop();
            name = t.getName();
        } else {
            App a = appRepository.requireById(req.getTargetId());
            ownerTeamId = a.getTeamId();
            currentLimit = a.getBudgetLimit();
            currentPct = a.getBudgetAlertPct() == null ? 80 : a.getBudgetAlertPct();
            currentStop = a.isBudgetHardStop();
            name = a.getName();
        }
        assertScope(ownerTeamId);
        BigDecimal limit = req.getBudgetLimit() == null ? currentLimit
                : CLEAR_SENTINEL.compareTo(req.getBudgetLimit()) == 0 ? null : req.getBudgetLimit();
        int pct = req.getAlertPct() == null ? currentPct : req.getAlertPct();
        boolean stop = req.getHardStop() == null ? currentStop : req.getHardStop();
        if (limit != null && limit.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ZoneBusinessException(GatewayBizError.BUDGET_INVALID, "预算金额须为正数或 -1 解限: " + limit);
        }
        if (stop && limit == null) {
            throw new ZoneBusinessException(GatewayBizError.BUDGET_INVALID, "开启硬停须已设置预算（先设金额再开停）");
        }
        if (team) {
            teamRepository.setBudget(req.getTargetId(), limit, pct, stop ? 1 : 0);
        } else {
            appRepository.setBudget(req.getTargetId(), limit, pct, stop ? 1 : 0);
        }
        String type = team ? UsageSnapshotQuery.TARGET_TEAM : UsageSnapshotQuery.TARGET_APP;
        usageSnapshot.invalidate(type, req.getTargetId());
        BigDecimal used = usageSnapshot.monthCost(type, req.getTargetId());
        return buildRow(type, req.getTargetId(), name, limit, pct, stop, used);
    }

    @Override
    public BudgetStatusSummaryRes status() {
        return guard("status", () -> {
            List<BudgetRowRes> budgeted = visibleBudgetedRows().stream()
                    .filter(r -> r.budgetLimit() != null)
                    .sorted(Comparator.comparing(BudgetRowRes::ratio, Comparator.reverseOrder()))
                    .toList();
            int watch = (int) budgeted.stream().filter(r -> BudgetState.WATCH.name().equals(r.status())).count();
            int over = (int) budgeted.stream().filter(r -> BudgetState.OVER.name().equals(r.status())).count();
            return new BudgetStatusSummaryRes(watch, over, budgeted);
        });
    }

    /** 管辖范围内的 团队+项目 预算行（未设预算亦出行，status=NONE 供直接配置）。 */
    private List<BudgetRowRes> visibleBudgetedRows() {
        ActorContext actor = ActorContextHolder.current();
        String month = YearMonth.now().toString();
        List<BudgetRowRes> out = new ArrayList<>();
        for (Team t : teamRepository.findAll()) {
            if (inView(actor, t.getId())) {
                BigDecimal used = usageSnapshot.monthCost(UsageSnapshotQuery.TARGET_TEAM, t.getId());
                out.add(buildRow(UsageSnapshotQuery.TARGET_TEAM, t.getId(), t.getName(),
                        t.getBudgetLimit(), t.getBudgetAlertPct() == null ? 80 : t.getBudgetAlertPct(),
                        t.isBudgetHardStop(), used));
            }
        }
        for (App a : appRepository.findAll()) {
            if (inView(actor, a.getTeamId())) {
                BigDecimal used = usageSnapshot.monthCost(UsageSnapshotQuery.TARGET_APP, a.getId());
                out.add(buildRow(UsageSnapshotQuery.TARGET_APP, a.getId(), a.getName(),
                        a.getBudgetLimit(), a.getBudgetAlertPct() == null ? 80 : a.getBudgetAlertPct(),
                        a.isBudgetHardStop(), used));
            }
        }
        // month 回填（record 重建，避免 buildRow 多算账期）
        return out.stream().map(r -> new BudgetRowRes(r.targetType(), r.targetId(), r.targetName(),
                r.budgetLimit(), r.alertPct(), r.hardStop(), r.monthUsed(), r.ratio(), r.status(), month)).toList();
    }

    private BudgetRowRes buildRow(String type, long id, String name, BigDecimal limit,
                                  int pct, boolean stop, BigDecimal used) {
        BudgetState state = limit == null ? BudgetState.NONE
                : stateOf(type, id, limit, pct, used);
        BigDecimal ratio = limit == null || limit.compareTo(BigDecimal.ZERO) <= 0 ? null
                : used.divide(limit, 4, RoundingMode.HALF_UP);
        return new BudgetRowRes(type, id, name, limit, pct, stop, used, ratio, state.name(), YearMonth.now().toString());
    }

    private static BudgetState stateOf(String type, long id, BigDecimal limit, int pct, BigDecimal used) {
        // 谓词与实体同源：借 BudgetRules 规则（实体 getter 路径不适用派生行，直接复用规则类）
        return com.zone.llmgateway.domain.valueobject.BudgetRules.stateOf(limit, pct, used);
    }

    private static int severity(String status) {
        return switch (status) {
            case "OVER" -> 3;
            case "WATCH" -> 2;
            case "NORMAL" -> 1;
            default -> 0;
        };
    }

    /** 视图范围：平台管理员/只读全量；团队管理员限管辖团队；无 actor 系统路径全量。 */
    private static boolean inView(ActorContext actor, Long teamId) {
        if (actor == null || actor.isPlatformAdmin()
                || ActorContext.MemberRoles.READ_ONLY.equals(actor.globalRole())) {
            return true;
        }
        return teamId != null && actor.managedTeamIds() != null && actor.managedTeamIds().contains(teamId);
    }

    private static void assertScope(Long teamId) {
        ActorContext actor = ActorContextHolder.current();
        if (actor == null || actor.inScope(teamId)) {
            return;
        }
        throw new ZoneBusinessException(BusinessError.FORBIDDEN, "无权限操作该团队预算");
    }

    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }
}

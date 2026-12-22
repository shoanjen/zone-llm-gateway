package com.zone.llmgateway.infrastructure.budget;

import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.gateway.BudgetGuard;
import com.zone.llmgateway.domain.gateway.UsageSnapshotQuery;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.domain.valueobject.BudgetDecision;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * 预算硬停判定实现（批 3a D5）：项目层优先、团队层次之；
 * 团队预算配置经 30s TTL 缓存——无预算配置的部署热路径稳定零 SQL/零快照查询（SC-006）。
 */
@Service
@RequiredArgsConstructor
public class BudgetGuardImpl implements BudgetGuard {

    private static final long TEAM_CACHE_TTL_MS = 30_000L;

    private final UsageSnapshotQuery usageSnapshot;
    private final TeamRepository teamRepository;

    /** id→设了硬停+预算的团队；null=未刷新 */
    private volatile Map<Long, Team> hardStopTeams;
    private final AtomicLong lastLoadMs = new AtomicLong(0);
    private LongSupplier clock = System::currentTimeMillis;

    void setClock(LongSupplier clock) {
        this.clock = clock;
    }

    @Override
    public BudgetDecision blockingFor(App app) {
        // 项目层
        if (app.isBudgetHardStop() && app.getBudgetLimit() != null) {
            var used = usageSnapshot.monthCost(UsageSnapshotQuery.TARGET_APP, app.getId());
            if (app.budgetBlocking(used)) {
                return new BudgetDecision(BudgetDecision.LAYER_APP, app.getAppCode(), used, app.getBudgetLimit());
            }
        }
        // 团队层（缓存命中判定，未设团队硬停预算时不触 monthCost）
        Long teamId = app.getTeamId();
        if (teamId != null) {
            Team team = hardStopTeams().get(teamId);
            if (team != null) {
                var used = usageSnapshot.monthCost(UsageSnapshotQuery.TARGET_TEAM, teamId);
                if (team.budgetBlocking(used)) {
                    return new BudgetDecision(BudgetDecision.LAYER_TEAM, team.getName(), used, team.getBudgetLimit());
                }
            }
        }
        return null;
    }

    private Map<Long, Team> hardStopTeams() {
        long now = clock.getAsLong();
        Map<Long, Team> snapshot = hardStopTeams;
        if (snapshot != null && now - lastLoadMs.get() < TEAM_CACHE_TTL_MS) {
            return snapshot;
        }
        Map<Long, Team> fresh = new HashMap<>();
        for (Team t : teamRepository.findAll()) {
            if (t.isBudgetHardStop() && t.getBudgetLimit() != null) {
                fresh.put(t.getId(), t);
            }
        }
        hardStopTeams = fresh;
        lastLoadMs.set(now);
        return fresh;
    }
}

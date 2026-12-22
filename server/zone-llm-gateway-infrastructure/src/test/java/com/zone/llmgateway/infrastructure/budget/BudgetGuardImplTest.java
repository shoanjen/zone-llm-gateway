package com.zone.llmgateway.infrastructure.budget;

import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.gateway.UsageSnapshotQuery;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.domain.valueobject.BudgetDecision;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 3a D5 预算硬停判定：项目层优先团队层；未开硬停/未设预算热路径零 monthCost 查询（SC-006）；
 * 团队配置经短 TTL 缓存（同一次刷新后连续判定不重复查团队表）。
 */
class BudgetGuardImplTest {

    private final UsageSnapshotQuery usage = mock(UsageSnapshotQuery.class);
    private final TeamRepository teams = mock(TeamRepository.class);
    private BudgetGuardImpl guard;

    @BeforeEach
    void setUp() {
        guard = new BudgetGuardImpl(usage, teams);
    }

    private App app(Long teamId, String limit, Integer pct, Integer stop) {
        App a = new App();
        a.setId(5L);
        a.setAppCode("demo");
        a.setStatus(1);
        a.setTeamId(teamId);
        if (limit != null) a.setBudgetLimit(new BigDecimal(limit));
        a.setBudgetAlertPct(pct);
        a.setBudgetHardStop(stop);
        return a;
    }

    @Test
    void noBudgetConfigured_shouldNotQueryUsage() {
        assertNull(guard.blockingFor(app(2L, null, 80, 0)));
        verify(usage, never()).monthCost(eq("APP"), anyLong());
    }

    @Test
    void budgetSetButNoHardStop_shouldNotQueryUsage() {
        assertNull(guard.blockingFor(app(2L, "100", 80, 0)));
        verify(usage, never()).monthCost(eq("APP"), anyLong());
    }

    @Test
    void appHardStopOver_shouldDecideAppLayer() {
        when(usage.monthCost(eq("APP"), eq(5L))).thenReturn(new BigDecimal("120"));
        BudgetDecision d = guard.blockingFor(app(2L, "100", 80, 1));
        assertEquals(BudgetDecision.LAYER_APP, d.layer());
        assertEquals(0, d.used().compareTo(new BigDecimal("120")));
        assertEquals(0, d.limit().compareTo(new BigDecimal("100")));
    }

    @Test
    void appNotOver_teamOver_shouldDecideTeamLayer() {
        when(usage.monthCost(eq("APP"), eq(5L))).thenReturn(new BigDecimal("50"));   // app 未超
        Team t = new Team();
        t.setId(2L);
        t.setName("infra");
        t.setBudgetLimit(new BigDecimal("900"));
        t.setBudgetAlertPct(80);
        t.setBudgetHardStop(1);
        when(teams.findAll()).thenReturn(List.of(t));
        when(usage.monthCost(eq("TEAM"), eq(2L))).thenReturn(new BigDecimal("980"));
        BudgetDecision d = guard.blockingFor(app(2L, "100", 80, 0));   // app 未开硬停
        assertEquals(BudgetDecision.LAYER_TEAM, d.layer());
        assertEquals("infra", d.targetName());
    }

    @Test
    void teamHardStopWithoutTeamBudget_shouldPass() {
        when(usage.monthCost(eq("APP"), eq(5L))).thenReturn(new BigDecimal("50"));
        when(teams.findAll()).thenReturn(List.of());
        assertNull(guard.blockingFor(app(2L, null, 80, 0)));
    }
}

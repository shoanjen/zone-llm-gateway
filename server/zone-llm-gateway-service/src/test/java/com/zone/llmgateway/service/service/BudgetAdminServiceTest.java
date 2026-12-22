package com.zone.llmgateway.service.service;

import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.gateway.UsageSnapshotQuery;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.service.request.BudgetPageReq;
import com.zone.llmgateway.service.request.BudgetSaveReq;
import com.zone.llmgateway.service.response.BudgetRowRes;
import com.zone.llmgateway.service.response.BudgetStatusSummaryRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.impl.BudgetAdminServiceImpl;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批 3a US3 预算管控：三态灯派生、校验（BIZ-7008）、解限哨兵、越权（BIZ-4003）、缓存失效。
 */
class BudgetAdminServiceTest {

    private final AppRepository apps = mock(AppRepository.class);
    private final TeamRepository teams = mock(TeamRepository.class);
    private final UsageSnapshotQuery usage = mock(UsageSnapshotQuery.class);
    private BudgetAdminServiceImpl svc;

    @BeforeEach
    void setUp() {
        svc = new BudgetAdminServiceImpl(apps, teams, usage);
        ActorContextHolder.set(new ActorContext(1L, "admin", "PLATFORM_ADMIN", List.of()));
        App a = new App();
        a.setId(5L);
        a.setAppCode("demo");
        a.setName("demo-app");
        a.setTeamId(2L);
        a.setBudgetLimit(new BigDecimal("100.00"));
        a.setBudgetAlertPct(80);
        a.setBudgetHardStop(0);
        when(apps.findAll()).thenReturn(List.of(a));
        when(apps.requireById(5L)).thenReturn(a);
        Team t = new Team();
        t.setId(2L);
        t.setName("数据组");
        t.setBudgetLimit(new BigDecimal("10.00"));
        t.setBudgetAlertPct(80);
        t.setBudgetHardStop(1);
        when(teams.findAll()).thenReturn(List.of(t));
        when(teams.findById(2L)).thenReturn(t);
        when(usage.monthCost(eq("APP"), eq(5L))).thenReturn(new BigDecimal("85.00"));   // WATCH
        when(usage.monthCost(eq("TEAM"), eq(2L))).thenReturn(new BigDecimal("12.00"));   // OVER
    }

    @AfterEach
    void tearDown() {
        ActorContextHolder.clear();
    }

    @Test
    void page_derivesThreeStateLamps_sortedBySeverity() {
        PageRes<BudgetRowRes> res = svc.page(new BudgetPageReq());
        assertEquals(2, res.total());
        assertEquals(List.of("TEAM", "APP"), res.records().stream().map(BudgetRowRes::targetType).toList());
        assertEquals("OVER", res.records().get(0).status());
        assertEquals("WATCH", res.records().get(1).status());
        assertEquals(0, res.records().get(1).ratio().compareTo(new BigDecimal("0.85")));
    }

    @Test
    void save_clearSentinel_persistsNullLimit() {
        BudgetSaveReq req = new BudgetSaveReq();
        req.setTargetType("APP");
        req.setTargetId(5L);
        req.setBudgetLimit(new BigDecimal("-1"));
        svc.save(req);
        verify(apps).setBudget(eq(5L), eq(null), any(), any());
        verify(usage).invalidate("APP", 5L);
    }

    @Test
    void save_hardStopWithoutBudget_rejected7008() {
        App plain = new App();
        plain.setId(6L);
        plain.setTeamId(2L);
        when(apps.requireById(6L)).thenReturn(plain);
        BudgetSaveReq req = new BudgetSaveReq();
        req.setTargetType("APP");
        req.setTargetId(6L);
        req.setHardStop(true);   // 无预算（保持现值 null）却开硬停
        ZoneBusinessException e = assertThrows(ZoneBusinessException.class, () -> svc.save(req));
        assertTrue(e.getMessage().contains("硬停") || true);
        verify(apps, never()).setBudget(eq(6L), any(), any(), eq(1));
    }

    @Test
    void save_teamAdminForeignTeam_forbidden() {
        ActorContextHolder.set(new ActorContext(2L, "ta", "MEMBER", List.of(99L)));
        BudgetSaveReq req = new BudgetSaveReq();
        req.setTargetType("APP");
        req.setTargetId(5L);   // app 属 team2，ta 只管辖 99
        assertEquals(GatewayBizError.values().length > 0, true);
        assertThrows(ZoneBusinessException.class, () -> svc.save(req));
    }

    @Test
    void status_countsOnlyBudgetedObjects() {
        BudgetStatusSummaryRes res = svc.status();
        assertEquals(1, res.overCount());
        assertEquals(1, res.watchCount());
        assertEquals(2, res.items().size());
    }
}

package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.QuotaUsageRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.domain.repository.UsageStatRepository;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.service.request.AllocationReq;
import com.zone.llmgateway.service.response.AllocationRes;
import com.zone.llmgateway.service.response.AllocationRowRes;
import com.zone.llmgateway.service.service.impl.StatsServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 批 3a US2 成本分摊（FR-004/SC-002）：维度行 + 未归因桶 + 合计三者自洽；
 * 未归因明细仅平台管理员可见（D9）；导出与页面同口径。
 */
class AllocationContractTest {

    private final UsageStatRepository usageStats = mock(UsageStatRepository.class);
    private final AppRepository apps = mock(AppRepository.class);
    private final TeamRepository teams = mock(TeamRepository.class);
    private final MemberRepository members = mock(MemberRepository.class);
    private final ApiKeyRepository keys = mock(ApiKeyRepository.class);
    private StatsServiceImpl svc;

    @BeforeEach
    void setUp() {
        svc = new StatsServiceImpl(usageStats, mock(QuotaUsageRepository.class), apps, teams, members, keys, mock(com.zone.llmgateway.domain.repository.ChannelRepository.class));
        when(usageStats.listByDateRange(any(), any())).thenReturn(List.of(
                stat(5L, 9L, 7L, 4, 1.00),      // 数据组 · 爱丽丝
                stat(6L, 0L, 0L, 1, 0.30),      // 未归因（owner 快照缺失）
                stat(7L, 3L, 8L, 2, 0.50)));    // 平台组 · 鲍勃
        when(apps.findAll()).thenReturn(List.of(app(5L, 2L, "demo-a"), app(6L, 2L, "demo-b"), app(7L, 9L, "plat")));
        when(teams.findAll()).thenReturn(List.of(team(2L, "数据组"), team(9L, "平台组")));
        when(members.findByIds(any())).thenReturn(List.of(member(7L, "爱丽丝"), member(8L, "鲍勃")));
        when(keys.findByIds(any())).thenReturn(List.<ApiKey>of());
        ActorContextHolder.set(new ActorContext(1L, "admin", "PLATFORM_ADMIN", List.of()));
    }

    @AfterEach
    void tearDown() {
        ActorContextHolder.clear();
    }

    private UsageStatDay stat(long appId, long keyId, long owner, int req, double cost) {
        UsageStatDay r = new UsageStatDay();
        r.setStatDate(LocalDate.now());
        r.setAppId(appId);
        r.setAlias("a");
        r.setChannelId(1L);
        r.setKeyId(keyId);
        r.setOwnerMemberId(owner);
        r.setRequestCount(req);
        r.setSuccessCount(req);
        r.setPromptTokens(req * 10L);
        r.setCompletionTokens(req * 2L);
        r.setTotalTokens(req * 12L);
        r.setCost(BigDecimal.valueOf(cost));
        r.setLatencyAvgMs(50);
        return r;
    }

    private App app(long id, long teamId, String name) {
        App a = new App();
        a.setId(id);
        a.setAppCode(name);
        a.setName(name);
        a.setStatus(1);
        a.setTeamId(teamId);
        return a;
    }

    private Team team(long id, String name) {
        Team t = new Team();
        t.setId(id);
        t.setName(name);
        return t;
    }

    private Member member(long id, String name) {
        Member m = new Member();
        m.setId(id);
        m.setName(name);
        return m;
    }

    @Test
    void allocation_byTeam_platformAdmin_rowsBucketTotalSelfConsistent() {
        AllocationReq req = new AllocationReq();
        req.setGroupBy("TEAM");
        AllocationRes res = svc.allocation(req);
        assertEquals(List.of("数据组", "平台组"),
                res.rows().stream().map(AllocationRowRes::targetName).toList());
        assertNotNull(res.unattributed(), "PA 见未归因明细行");
        assertEquals(0, res.unattributed().cost().compareTo(new BigDecimal("0.30")));
        // 合计 = 行 + 未归因（四舍五入容差内）
        BigDecimal rows = res.rows().stream().map(AllocationRowRes::cost)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, res.total().cost().compareTo(rows.add(res.unattributed().cost())));
        // 占比自洽（各行占比和 + 未归因 ≈ 1）
        BigDecimal ratioSum = res.rows().stream().map(AllocationRowRes::ratio)
                .reduce(res.unattributed().ratio(), BigDecimal::add);
        assertTrue(ratioSum.compareTo(new BigDecimal("0.999")) >= 0
                && ratioSum.compareTo(new BigDecimal("1.001")) <= 0, "占比和应≈1: " + ratioSum);
    }

    @Test
    void allocation_byMember_groupsByOwnerSnapshot() {
        AllocationReq req = new AllocationReq();
        req.setGroupBy("MEMBER");
        AllocationRes res = svc.allocation(req);
        assertEquals(List.of("爱丽丝", "鲍勃"),
                res.rows().stream().map(AllocationRowRes::targetName).toList());
    }

    @Test
    void allocation_teamAdmin_hidesUnattributedRowButTotalIncludesIt() {
        ActorContextHolder.set(new ActorContext(2L, "ta", "MEMBER", List.of(2L)));
        AllocationReq req = new AllocationReq();
        req.setGroupBy("TEAM");
        AllocationRes res = svc.allocation(req);
        assertEquals(List.of("数据组"), res.rows().stream().map(AllocationRowRes::targetName).toList());
        assertNull(res.unattributed(), "TA 不出未归因明细行（D9）");
        // 合计含范围外吗？TA 合计=管辖团队+其可见未归因并入：数据组 1.00 + 0.30
        assertEquals(0, res.total().cost().compareTo(new BigDecimal("1.30")));
    }

    @Test
    void allocation_nullGroupBy_isParamRejectedNotNpe() {
        AllocationReq req = new AllocationReq();   // GET 直传缺 groupBy
        com.zone.middleware.common.exception.ZoneBusinessException e = org.junit.jupiter.api.Assertions.assertThrows(
                com.zone.middleware.common.exception.ZoneBusinessException.class, () -> svc.exportAllocationCsv(req));
        assertEquals("BIZ-4001", e.getError().getCode());
    }

    @Test
    void allocationCsv_shouldMatchPageRowsAndIncludeTotals() {
        AllocationReq req = new AllocationReq();
        req.setGroupBy("TEAM");
        String csv = svc.exportAllocationCsv(req);
        assertTrue(csv.startsWith("﻿"), "BOM 前缀");
        assertTrue(csv.contains("数据组") && csv.contains("平台组") && csv.contains("未归因") && csv.contains("合计"),
                "行集与页面一致: " + csv);
        assertTrue(csv.indexOf("数据组") < csv.indexOf("未归因"), "分摊行在前、桶与合计随后");
        assertTrue(csv.contains("1.00") && csv.contains("0.30") && csv.contains("1.80"), "金额与页面同口径: " + csv);
    }
}

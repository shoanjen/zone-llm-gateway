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
import com.zone.llmgateway.service.request.KeyStatsPageReq;
import com.zone.llmgateway.service.request.MemberStatsReq;
import com.zone.llmgateway.service.request.RangeReq;
import com.zone.llmgateway.service.response.GroupRowRes;
import com.zone.llmgateway.service.response.KeyUsageRowRes;
import com.zone.llmgateway.service.response.MemberUsageRowRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.impl.StatsServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 批 3a US1 三维报表（FR-002/003/005/017）：团队/成员/密钥维度聚合、
 * 未归因桶按角色裁剪（D9）、RBAC 范围过滤、服务端分页无隐形上限（FR-017）。
 */
class StatsGovernanceTest {

    private final UsageStatRepository usageStats = mock(UsageStatRepository.class);
    private final AppRepository apps = mock(AppRepository.class);
    private final TeamRepository teams = mock(TeamRepository.class);
    private final MemberRepository members = mock(MemberRepository.class);
    private final ApiKeyRepository keys = mock(ApiKeyRepository.class);
    private StatsServiceImpl svc;

    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void setUp() {
        svc = new StatsServiceImpl(usageStats, mock(QuotaUsageRepository.class), apps,
                teams, members, keys, mock(com.zone.llmgateway.domain.repository.ChannelRepository.class));
        when(usageStats.listByDateRange(any(), any())).thenReturn(List.of(
                stat(5L, "alias-a", 1L, 9L, 7L, 4, 4, 120, "1.00"),
                stat(5L, "alias-a", 1L, 0L, 0L, 1, 0, 0, "0.00"),   // 未归因
                stat(7L, "alias-b", 2L, 3L, 8L, 2, 2, 60, "0.50")));
        when(apps.findAll()).thenReturn(List.of(app(5L, 2L), app(6L, 2L), app(7L, 9L)));
        when(teams.findAll()).thenReturn(List.of(team(2L, "数据组"), team(9L, "平台组")));
        when(members.findByIds(any())).thenReturn(List.of(member(7L, "爱丽丝"), member(8L, "鲍勃")));
        when(keys.findByIds(any())).thenReturn(List.of(key(9L, "ci-bot", 10, 2, 500000L)));
        ActorContextHolder.set(new ActorContext(1L, "admin", "PLATFORM_ADMIN", List.of()));
    }

    @AfterEach
    void tearDown() {
        ActorContextHolder.clear();
    }

    private UsageStatDay stat(long appId, String alias, long channelId, long keyId, long owner,
                              int req, int succ, long tokens, String cost) {
        UsageStatDay r = new UsageStatDay();
        r.setStatDate(today);
        r.setAppId(appId);
        r.setAlias(alias);
        r.setChannelId(channelId);
        r.setKeyId(keyId);
        r.setOwnerMemberId(owner);
        r.setRequestCount(req);
        r.setSuccessCount(succ);
        r.setPromptTokens(tokens / 2);
        r.setCompletionTokens(tokens / 2);
        r.setTotalTokens(tokens);
        r.setCost(new BigDecimal(cost));
        r.setLatencyAvgMs(100);
        r.setTtftAvgMs(50);
        return r;
    }

    private App app(long id, long teamId) {
        App a = new App();
        a.setId(id);
        a.setAppCode("a" + id);
        a.setName("app-" + id);
        a.setStatus(1);
        a.setTeamId(teamId);
        return a;
    }

    private Team team(long id, String name) {
        Team t = new Team();
        t.setId(id);
        t.setName(name);
        t.setStatus(1);
        return t;
    }

    private Member member(long id, String name) {
        Member m = new Member();
        m.setId(id);
        m.setName(name);
        m.setStatus(1);
        return m;
    }

    private ApiKey key(long id, String name, Integer qpm, Integer conc, Long daily) {
        ApiKey k = new ApiKey();
        k.setId(id);
        k.setName(name);
        k.setAppId(5L);
        k.setKeyPrefix("sk-llm-3fA912345");
        k.setStatus(1);
        k.setQpmLimit(qpm);
        k.setConcurrencyLimit(conc);
        k.setDailyTokenQuota(daily);
        k.setOwnerMemberId(7L);
        return k;
    }

    @Test
    void byTeam_deletedAppRow_fallsIntoUnlabeledBucket_notNpe() {
        when(usageStats.listByDateRange(any(), any())).thenReturn(List.of(
                stat(999L, "x", 1L, 9L, 7L, 1, 1, 10, "0.10")));   // 应用已删，无团队归属
        List<GroupRowRes> rows = svc.byTeam(new RangeReq());
        assertEquals(List.of(StatsServiceImpl.UNATTRIBUTED_LABEL), rows.stream().map(GroupRowRes::key).toList());
    }

    @Test
    void byTeam_platformAdmin_teamAttributionAlwaysComplete() {
        // D1：日账行 appId 恒有值 → 团队维度无未归因（未归因桶属密钥/成员维度与分摊视图）
        List<GroupRowRes> rows = svc.byTeam(new RangeReq());
        List<Object> keys = rows.stream().map(GroupRowRes::key).toList();
        assertTrue(keys.containsAll(List.of("数据组", "平台组")), "团队行缺失: " + keys);
        GroupRowRes data = rows.stream().filter(r -> "数据组".equals(r.key())).findFirst().orElseThrow();
        assertEquals(5, data.requests(), "key0 行仍计入所在团队");
        assertEquals(0, data.cost().compareTo(new BigDecimal("1.00")));
    }

    @Test
    void byTeam_teamAdmin_scopedToManagedTeam_andHidesUnattributed() {
        ActorContextHolder.set(new ActorContext(2L, "ta", "MEMBER", List.of(2L)));
        // 团队管理员的 managedTeam 标记 TEAM_ADMIN 语义由 ActorContext.isTeamAdmin 裁决（globalRole=MEMBER+管辖团队）
        List<GroupRowRes> rows = svc.byTeam(new RangeReq());
        List<Object> keys = rows.stream().map(GroupRowRes::key).toList();
        assertEquals(List.of("数据组"), keys);
    }

    @Test
    void byMember_groupsByKeyOwnerSnapshot() {
        List<MemberUsageRowRes> rows = svc.byMember(new MemberStatsReq());
        assertEquals(2, rows.size(), "owner0 未归因不出行: " + rows);
        MemberUsageRowRes alice = rows.stream().filter(r -> r.memberId() == 7L).findFirst().orElseThrow();
        assertEquals("爱丽丝", alice.name());
        assertEquals(4, alice.requestCount());
        assertEquals(0, alice.cost().compareTo(new BigDecimal("1.00")));
    }

    @Test
    void byMember_teamAdmin_scopeFiltersOutForeignTeamMembers() {
        ActorContextHolder.set(new ActorContext(2L, "ta", "MEMBER", List.of(2L)));
        List<MemberUsageRowRes> rows = svc.byMember(new MemberStatsReq());
        assertEquals(List.of(7L), rows.stream().map(MemberUsageRowRes::memberId).toList());
    }

    @Test
    void byKey_pagedWithLimitsAndDeletedKeyFallback() {
        KeyStatsPageReq req = new KeyStatsPageReq();
        req.setPage(1);
        req.setSize(1);
        PageRes<KeyUsageRowRes> page = svc.byKey(req);
        assertEquals(2, page.total(), "两把密钥（9 在册、3 已删除回退行）");
        KeyUsageRowRes first = page.records().get(0);
        assertEquals(9L, first.keyId(), "成本降序首行");
        assertEquals("ci-bot", first.keyName());
        assertEquals("sk-llm-3fA91…2345", first.maskedPrefix());
        assertEquals(10, first.qpmLimit());
        assertEquals(500000L, first.dailyTokenQuota());
        assertEquals(120L, first.todayTokens());
        assertEquals("爱丽丝", first.memberName());

        req.setPage(2);
        KeyUsageRowRes second = svc.byKey(req).records().get(0);
        assertEquals(3L, second.keyId());
        assertTrue(second.keyName().contains("#3"), "缺失密钥回退标签: " + second.keyName());
    }

    @Test
    void byKey_emptyRange_returnsEmptyPage() {
        when(usageStats.listByDateRange(any(), any())).thenReturn(List.of());
        PageRes<KeyUsageRowRes> page = svc.byKey(new KeyStatsPageReq());
        assertEquals(0, page.total());
        assertEquals(0, page.records().size());
    }
}

package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.IdentitySource;
import com.zone.llmgateway.domain.entity.LoginIdentity;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.SyncRun;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwIdentitySourceDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwLoginIdentityDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwMemberDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwSyncRunDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwTeamDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwTeamMemberDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwIdentitySourceMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwLoginIdentityMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwMemberMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwSyncRunMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwTeamMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwTeamMemberMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 身份域仓储实现用例（批 2 T007，Mockito 纯单测——LambdaQueryWrapper 列解析懒执行不触库）：
 * 委托/翻译/自增回写/替换语义/upsert 分支/分页钳制 min(size,1000)（data-model.md 关键查询路径）。
 */
class IdentityRepositoriesImplTest {

    // ===== TeamRepositoryImpl =====

    @Test
    void teamSave_insertsRowAndBackfillsId() {
        GwTeamMapper mapper = mock(GwTeamMapper.class);
        TeamRepositoryImpl repo = new TeamRepositoryImpl(mapper);
        when(mapper.insert(any(GwTeamDO.class))).thenAnswer(inv -> {
            inv.getArgument(0, GwTeamDO.class).setId(7L);
            return 1;
        });
        Team t = new Team();
        t.setCode("t1");
        t.setName("团队一");
        t.setStatus(1);
        repo.save(t);
        ArgumentCaptor<GwTeamDO> cap = ArgumentCaptor.forClass(GwTeamDO.class);
        verify(mapper).insert(cap.capture());
        assertEquals("t1", cap.getValue().getCode());
        assertEquals(7L, t.getId(), "自增 id 应回写实体");
    }

    @Test
    void teamPage_clampsSizeTo1000() {
        GwTeamMapper mapper = mock(GwTeamMapper.class);
        TeamRepositoryImpl repo = new TeamRepositoryImpl(mapper);
        when(mapper.selectPage(any(), any())).thenAnswer(inv -> inv.getArgument(0));
        repo.page(new PageQuery(1, 5000, null));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Page<GwTeamDO>> cap = ArgumentCaptor.forClass(Page.class);
        verify(mapper).selectPage(cap.capture(), any());
        assertEquals(1000L, cap.getValue().getSize(), "团队分页钳制应为 min(size,1000)");
    }

    @Test
    void teamFindByCode_translatesOrReturnsNull() {
        GwTeamMapper mapper = mock(GwTeamMapper.class);
        TeamRepositoryImpl repo = new TeamRepositoryImpl(mapper);
        GwTeamDO row = new GwTeamDO();
        row.setId(3L);
        row.setCode("t1");
        row.setName("团队一");
        when(mapper.selectOne(any())).thenReturn(row, (GwTeamDO) null);
        assertEquals("t1", repo.findByCode("t1").getCode());
        assertNull(repo.findByCode("missing"));
    }

    // ===== MemberRepositoryImpl =====

    @Test
    void memberFindByUsername_translatesOrReturnsNull() {
        GwMemberMapper mapper = mock(GwMemberMapper.class);
        MemberRepositoryImpl repo = new MemberRepositoryImpl(mapper);
        GwMemberDO row = new GwMemberDO();
        row.setId(5L);
        row.setUsername("admin");
        row.setGlobalRole(Member.ROLE_PLATFORM_ADMIN);
        when(mapper.selectOne(any())).thenReturn(row, (GwMemberDO) null);
        assertEquals(Member.ROLE_PLATFORM_ADMIN, repo.findByUsername("admin").getGlobalRole());
        assertNull(repo.findByUsername("ghost"));
    }

    @Test
    void memberSave_backfillsId_andRecordLoginPatches() {
        GwMemberMapper mapper = mock(GwMemberMapper.class);
        MemberRepositoryImpl repo = new MemberRepositoryImpl(mapper);
        when(mapper.insert(any(GwMemberDO.class))).thenAnswer(inv -> {
            inv.getArgument(0, GwMemberDO.class).setId(9L);
            return 1;
        });
        Member m = new Member();
        m.setUsername("u1");
        repo.save(m);
        assertEquals(9L, m.getId());
        LocalDateTime at = LocalDateTime.of(2026, 12, 20, 9, 0);
        repo.recordLogin(9L, at);
        ArgumentCaptor<GwMemberDO> cap = ArgumentCaptor.forClass(GwMemberDO.class);
        verify(mapper).updateById(cap.capture());
        assertEquals(9L, cap.getValue().getId());
        assertEquals(at, cap.getValue().getLastLoginAt());
    }

    @Test
    void memberCountEnabledPlatformAdmins_delegatesSelectCount() {
        GwMemberMapper mapper = mock(GwMemberMapper.class);
        MemberRepositoryImpl repo = new MemberRepositoryImpl(mapper);
        when(mapper.selectCount(any())).thenReturn(2L);
        assertEquals(2L, repo.countEnabledPlatformAdmins());
    }

    @Test
    void memberPage_clampsSizeTo1000() {
        GwMemberMapper mapper = mock(GwMemberMapper.class);
        MemberRepositoryImpl repo = new MemberRepositoryImpl(mapper);
        when(mapper.selectPage(any(), any())).thenAnswer(inv -> inv.getArgument(0));
        repo.page(new PageQuery(1, 5000, "kw"));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Page<GwMemberDO>> cap = ArgumentCaptor.forClass(Page.class);
        verify(mapper).selectPage(cap.capture(), any());
        assertEquals(1000L, cap.getValue().getSize());
    }

    // ===== TeamMemberRepositoryImpl =====

    @Test
    void teamMemberReplaceForMember_deletesThenInsertsAll() {
        GwTeamMemberMapper mapper = mock(GwTeamMemberMapper.class);
        TeamMemberRepositoryImpl repo = new TeamMemberRepositoryImpl(mapper);
        TeamMember a = new TeamMember();
        a.setTeamId(1L);
        a.setMemberId(9L);
        a.setTeamRole(TeamMember.ROLE_TEAM_ADMIN);
        TeamMember b = new TeamMember();
        b.setTeamId(2L);
        b.setMemberId(9L);
        b.setTeamRole(TeamMember.ROLE_MEMBER);
        repo.replaceForMember(9L, List.of(a, b));
        verify(mapper).delete(any());
        ArgumentCaptor<GwTeamMemberDO> cap = ArgumentCaptor.forClass(GwTeamMemberDO.class);
        verify(mapper, times(2)).insert(cap.capture());
        assertEquals(List.of(1L, 2L), cap.getAllValues().stream().map(GwTeamMemberDO::getTeamId).toList());
        assertEquals(TeamMember.ROLE_TEAM_ADMIN, cap.getAllValues().get(0).getTeamRole());
    }

    @Test
    void teamMemberCountByTeam_delegatesSelectCount() {
        GwTeamMemberMapper mapper = mock(GwTeamMemberMapper.class);
        TeamMemberRepositoryImpl repo = new TeamMemberRepositoryImpl(mapper);
        when(mapper.selectCount(any())).thenReturn(4L);
        assertEquals(4L, repo.countByTeam(1L));
    }

    // ===== LoginIdentityRepositoryImpl =====

    @Test
    void loginIdentityFindByExternal_translatesOrReturnsNull() {
        GwLoginIdentityMapper mapper = mock(GwLoginIdentityMapper.class);
        LoginIdentityRepositoryImpl repo = new LoginIdentityRepositoryImpl(mapper);
        GwLoginIdentityDO row = new GwLoginIdentityDO();
        row.setId(2L);
        row.setSource(Member.SOURCE_FEISHU);
        row.setExternalId("ou_x");
        when(mapper.selectOne(any())).thenReturn(row, (GwLoginIdentityDO) null);
        LoginIdentity found = repo.findByExternal(Member.SOURCE_FEISHU, "ou_x");
        assertEquals("ou_x", found.getExternalId());
        assertNull(repo.findByExternal(Member.SOURCE_FEISHU, "missing"));
    }

    // ===== IdentitySourceRepositoryImpl =====

    @Test
    void identitySourceSave_insertsWhenAbsent_updatesWhenPresent() {
        GwIdentitySourceMapper mapper = mock(GwIdentitySourceMapper.class);
        IdentitySourceRepositoryImpl repo = new IdentitySourceRepositoryImpl(mapper);
        IdentitySource s = new IdentitySource();
        s.setType(Member.SOURCE_FEISHU);
        s.setEnabled(1);
        // 分支一：不存在 → insert 回写 id
        when(mapper.selectOne(any())).thenReturn(null);
        when(mapper.insert(any(GwIdentitySourceDO.class))).thenAnswer(inv -> {
            inv.getArgument(0, GwIdentitySourceDO.class).setId(6L);
            return 1;
        });
        repo.save(s);
        assertEquals(6L, s.getId());
        // 分支二：已存在 → updateById（保留原 id，不新插）
        GwIdentitySourceDO existing = new GwIdentitySourceDO();
        existing.setId(6L);
        existing.setType(Member.SOURCE_FEISHU);
        when(mapper.selectOne(any())).thenReturn(existing);
        IdentitySource s2 = new IdentitySource();
        s2.setType(Member.SOURCE_FEISHU);
        s2.setEnabled(0);
        repo.save(s2);
        ArgumentCaptor<GwIdentitySourceDO> cap = ArgumentCaptor.forClass(GwIdentitySourceDO.class);
        verify(mapper).updateById(cap.capture());
        assertEquals(6L, cap.getValue().getId());
        assertSame(s2.getType(), cap.getValue().getType());
        verify(mapper, times(1)).insert(any(GwIdentitySourceDO.class));
    }

    // ===== SyncRunRepositoryImpl =====

    @Test
    void syncRunSave_backfillsId_andPageClampsSize() {
        GwSyncRunMapper mapper = mock(GwSyncRunMapper.class);
        SyncRunRepositoryImpl repo = new SyncRunRepositoryImpl(mapper);
        when(mapper.insert(any(GwSyncRunDO.class))).thenAnswer(inv -> {
            inv.getArgument(0, GwSyncRunDO.class).setId(11L);
            return 1;
        });
        SyncRun run = new SyncRun();
        run.setSourceType(Member.SOURCE_FEISHU);
        repo.save(run);
        assertEquals(11L, run.getId());

        when(mapper.selectPage(any(), any())).thenAnswer(inv -> inv.getArgument(0));
        repo.page(Member.SOURCE_FEISHU, new PageQuery(1, 2000, null));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Page<GwSyncRunDO>> cap = ArgumentCaptor.forClass(Page.class);
        verify(mapper).selectPage(cap.capture(), any());
        assertEquals(1000L, cap.getValue().getSize(), "同步历史分页钳制应为 min(size,1000)");
    }
}

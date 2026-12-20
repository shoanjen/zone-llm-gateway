package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.TeamMemberRoleReq;
import com.zone.llmgateway.service.request.TeamPageReq;
import com.zone.llmgateway.service.request.TeamUpsertReq;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.TeamRes;
import com.zone.llmgateway.service.service.impl.TeamAdminServiceImpl;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 团队管理用例测试（批 2 US1/T013/T017）：编码唯一/默认团队删除守卫/有项目或有成员删除守卫/
 * 角色设置 upsert/分页委托与计数富化（FR-001/FR-004/FR-006）。
 */
class TeamAdminServiceImplTest {

    private final TeamRepository teamRepository = mock(TeamRepository.class);
    private final TeamMemberRepository teamMemberRepository = mock(TeamMemberRepository.class);
    private final AppRepository appRepository = mock(AppRepository.class);
    private final TeamAdminService service = new TeamAdminServiceImpl(teamRepository, teamMemberRepository, appRepository);

    private Team team(long id, String code, String name) {
        Team t = new Team();
        t.setId(id);
        t.setCode(code);
        t.setName(name);
        t.setStatus(1);
        t.setSource(Team.SOURCE_LOCAL);
        return t;
    }

    private TeamUpsertReq upsertReq(Long id, String code, String name, Integer status) {
        TeamUpsertReq req = new TeamUpsertReq();
        req.setId(id);
        req.setCode(code);
        req.setName(name);
        req.setStatus(status);
        return req;
    }

    @Test
    void create_duplicateCode_shouldConflict() {
        when(teamRepository.findByCode("t1")).thenReturn(team(1L, "t1", "已存在"));
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> service.create(upsertReq(null, "t1", "新团队", null)));
        assertEquals("BIZ-4005", ex.getError().getCode());
        verify(teamRepository, never()).save(any());
    }

    @Test
    void create_valid_shouldSaveLocalEnabledTeam() {
        when(teamRepository.findByCode("t1")).thenReturn(null);
        TeamRes res = service.create(upsertReq(null, "t1", "团队一", null));
        ArgumentCaptor<Team> cap = ArgumentCaptor.forClass(Team.class);
        verify(teamRepository).save(cap.capture());
        assertEquals("t1", cap.getValue().getCode());
        assertEquals(Team.SOURCE_LOCAL, cap.getValue().getSource());
        assertEquals(Integer.valueOf(1), cap.getValue().getStatus());
        assertEquals("t1", res.code());
    }

    @Test
    void create_blankName_shouldParamInvalid() {
        assertThrows(ZoneBusinessException.class, () -> service.create(upsertReq(null, "t1", "  ", null)));
        verify(teamRepository, never()).save(any());
    }

    @Test
    void update_missingTeam_shouldNotFound() {
        when(teamRepository.findById(9L)).thenReturn(null);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> service.update(upsertReq(9L, null, "新名", 1)));
        assertEquals("BIZ-4004", ex.getError().getCode());
    }

    @Test
    void update_shouldRenameOnly() {
        when(teamRepository.findById(1L)).thenReturn(team(1L, "t1", "旧名"), team(1L, "t1", "新名"));
        TeamRes res = service.update(upsertReq(1L, null, "新名", 1));
        ArgumentCaptor<Team> cap = ArgumentCaptor.forClass(Team.class);
        verify(teamRepository).update(cap.capture());
        assertEquals("新名", cap.getValue().getName());
        assertNull(cap.getValue().getCode(), "部分更新语义：code=null 不落库（编码创建后不可变）");
        assertEquals("新名", res.name());
    }

    @Test
    void delete_defaultTeam_shouldRejected() {
        when(teamRepository.findById(1L)).thenReturn(team(1L, "default", "默认团队"));
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> service.delete(idReq(1L)));
        assertEquals("BIZ-4005", ex.getError().getCode());
        verify(teamRepository, never()).delete(1L);
    }

    @Test
    void delete_withProjects_shouldRejected() {
        when(teamRepository.findById(2L)).thenReturn(team(2L, "t2", "有项目"));
        when(appRepository.countByTeam(2L)).thenReturn(3L);
        when(teamMemberRepository.countByTeam(2L)).thenReturn(0L);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> service.delete(idReq(2L)));
        assertEquals("BIZ-4005", ex.getError().getCode());
        verify(teamRepository, never()).delete(2L);
    }

    @Test
    void delete_withMembers_shouldRejected() {
        when(teamRepository.findById(2L)).thenReturn(team(2L, "t2", "有成员"));
        when(appRepository.countByTeam(2L)).thenReturn(0L);
        when(teamMemberRepository.countByTeam(2L)).thenReturn(2L);
        assertThrows(ZoneBusinessException.class, () -> service.delete(idReq(2L)));
    }

    @Test
    void delete_emptyTeam_shouldSucceed() {
        when(teamRepository.findById(3L)).thenReturn(team(3L, "t3", "空团队"));
        when(appRepository.countByTeam(3L)).thenReturn(0L);
        when(teamMemberRepository.countByTeam(3L)).thenReturn(0L);
        DeletedRes res = service.delete(idReq(3L));
        assertEquals(3L, res.id());
        verify(teamRepository).delete(3L);
    }

    @Test
    void setMemberRole_shouldUpsertMembership() {
        when(teamRepository.findById(1L)).thenReturn(team(1L, "t1", "团队一"));
        TeamMemberRoleReq req = new TeamMemberRoleReq();
        req.setTeamId(1L);
        req.setMemberId(7L);
        req.setTeamRole("TEAM_ADMIN");
        service.setMemberRole(req);
        ArgumentCaptor<TeamMember> cap = ArgumentCaptor.forClass(TeamMember.class);
        verify(teamMemberRepository).save(cap.capture());
        assertEquals(1L, cap.getValue().getTeamId());
        assertEquals(7L, cap.getValue().getMemberId());
        assertEquals("TEAM_ADMIN", cap.getValue().getTeamRole());
    }

    @Test
    void page_shouldDelegateAndEnrichCounts() {
        TeamPageReq req = new TeamPageReq();
        req.setPage(1);
        req.setSize(20);
        req.setKeyword("t");
        when(teamRepository.page(new PageQuery(1, 20, "t")))
                .thenReturn(new PageResult<>(List.of(team(1L, "t1", "团队一")), 1));
        when(teamMemberRepository.countByTeamGrouped()).thenReturn(java.util.Map.of(1L, 2L));
        when(appRepository.countByTeamGrouped()).thenReturn(java.util.Map.of(1L, 5L));
        PageRes<TeamRes> res = service.page(req);
        assertEquals(1, res.records().size());
        assertEquals(2L, res.records().get(0).memberCount());
        assertEquals(5L, res.records().get(0).projectCount());
        assertEquals(1, res.total());
    }

    private IdReq idReq(long id) {
        IdReq req = new IdReq();
        req.setId(id);
        return req;
    }
}

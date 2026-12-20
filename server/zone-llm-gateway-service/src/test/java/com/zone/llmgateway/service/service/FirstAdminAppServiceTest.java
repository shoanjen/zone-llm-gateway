package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.request.AdminInitCmd;
import com.zone.llmgateway.service.service.impl.FirstAdminAppServiceImpl;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 首管理员初始化用例测试（批 2 T010 改写为成员模型）：
 * 零成员+密码创建（BCrypt + 默认团队 + 团队成员关系）/已有成员跳过不覆盖/未配密码跳过/
 * 入参定界/并发首启幂等（DuplicateKey 视为已创建）/默认团队已存在复用。
 */
class FirstAdminAppServiceTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final TeamRepository teamRepository = mock(TeamRepository.class);
    private final TeamMemberRepository teamMemberRepository = mock(TeamMemberRepository.class);
    private final FirstAdminAppService service =
            new FirstAdminAppServiceImpl(memberRepository, teamRepository, teamMemberRepository);

    @Test
    void emptyMembersWithPassword_shouldCreatePlatformAdminWithDefaultTeam() {
        when(memberRepository.count()).thenReturn(0L);
        Team defaultTeam = new Team();
        defaultTeam.setId(1L);
        defaultTeam.setCode("default");
        when(teamRepository.findByCode("default")).thenReturn(defaultTeam);

        assertTrue(service.ensureFirstAdmin(new AdminInitCmd("admin", "test-pass-123")));

        ArgumentCaptor<Member> memberCap = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).save(memberCap.capture());
        Member member = memberCap.getValue();
        assertEquals("admin", member.getUsername());
        assertEquals(Member.ROLE_PLATFORM_ADMIN, member.getGlobalRole());
        assertEquals(Member.SOURCE_LOCAL, member.getSource());
        assertNotEquals("test-pass-123", member.getPasswordHash(), "密码不得明文入库");
        assertTrue(new BCryptPasswordEncoder().matches("test-pass-123", member.getPasswordHash()));

        ArgumentCaptor<TeamMember> tmCap = ArgumentCaptor.forClass(TeamMember.class);
        verify(teamMemberRepository).save(tmCap.capture());
        assertEquals(1L, tmCap.getValue().getTeamId());
        assertEquals(TeamMember.ROLE_MEMBER, tmCap.getValue().getTeamRole());
        verify(teamRepository, never()).save(any());
    }

    @Test
    void defaultTeamMissing_shouldCreateIt() {
        when(memberRepository.count()).thenReturn(0L);
        when(teamRepository.findByCode("default")).thenReturn(null);
        service.ensureFirstAdmin(new AdminInitCmd("admin", "test-pass-123"));
        ArgumentCaptor<Team> teamCap = ArgumentCaptor.forClass(Team.class);
        verify(teamRepository).save(teamCap.capture());
        assertEquals("default", teamCap.getValue().getCode());
    }

    @Test
    void existingMembers_shouldSkipAndNeverOverwrite() {
        when(memberRepository.count()).thenReturn(1L);
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", "test-pass-123")));
        verify(memberRepository, never()).save(any());
        verify(teamMemberRepository, never()).save(any());
    }

    @Test
    void emptyMembersWithoutPassword_shouldSkip() {
        when(memberRepository.count()).thenReturn(0L);
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", "")));
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", null)));
        verify(memberRepository, never()).save(any());
    }

    @Test
    void invalidInputs_shouldThrowParamInvalid() {
        when(memberRepository.count()).thenReturn(0L);
        assertThrows(ZoneBusinessException.class,
                () -> service.ensureFirstAdmin(new AdminInitCmd("a".repeat(33), "test-pass-123")));
        assertThrows(ZoneBusinessException.class,
                () -> service.ensureFirstAdmin(new AdminInitCmd("admin", "short7")));
        assertThrows(ZoneBusinessException.class,
                () -> service.ensureFirstAdmin(new AdminInitCmd("admin", "x".repeat(73))));
    }

    @Test
    void duplicateKeyOnConcurrentFirstBoot_shouldTreatAsCreated() {
        when(memberRepository.count()).thenReturn(0L);
        when(teamRepository.findByCode("default")).thenReturn(new Team());
        doThrow(new DuplicateKeyException("uk_member_username")).when(memberRepository).save(any());
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", "test-pass-123")));
    }
}

package com.zone.llmgateway.web.auth;

import com.alibaba.fastjson2.JSON;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.entity.TeamMember;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.TeamMemberRepository;
import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.security.context.ZoneUserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * RBAC 拦截器测试（批 2 US3/T029/T036）：四角色矩阵/无注解放行/会话缺 globalRole 兜底查库/
 * 拦截后 ActorContext 可取且 afterCompletion 清理。上下文按 suite 机制装填
 * （request attribute + RequestContextHolder，与 ZoneSignCheckInterceptor 写入侧同构）。
 */
class RoleCheckInterceptorTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final TeamMemberRepository teamMemberRepository = mock(TeamMemberRepository.class);
    private final com.zone.llmgateway.domain.repository.TeamRepository teamRepository = mock(com.zone.llmgateway.domain.repository.TeamRepository.class);
    private final RoleCheckInterceptor interceptor = new RoleCheckInterceptor(
            new com.zone.llmgateway.service.service.impl.ActorQueryServiceImpl(memberRepository, teamMemberRepository, teamRepository));

    static class Demo {
        @RequireRole({RequireRole.PLATFORM_ADMIN})
        void adminOnly() {
        }

        @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN})
        void adminOrTeamAdmin() {
        }

        @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.READ_ONLY})
        void readOnlyAllowed() {
        }

        @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.MEMBER})
        void anyMember() {
        }

        void open() {
        }
    }

    private HandlerMethod handler(String methodName) throws NoSuchMethodException {
        Method m = Demo.class.getDeclaredMethod(methodName);
        return new HandlerMethod(new Demo(), m);
    }

    private Member member(String role, int status) {
        Member m = new Member();
        m.setId(7L);
        m.setUsername("alice");
        m.setGlobalRole(role);
        m.setStatus(status);
        return m;
    }

    /** 构建已登录请求：ZoneUserContext attribute 携带 AdminSession rawJson（suite requireLogin 写入侧同构）。 */
    private MockHttpServletRequest loggedInRequest(String userId, String username, String globalRole) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute(ZoneUserContext.REQUEST_ATTRIBUTE,
                new ZoneUserContext("tok", JSON.toJSONString(new AdminSession(userId, username, globalRole))));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
        return req;
    }

    @AfterEach
    void reset() {
        RequestContextHolder.resetRequestAttributes();
        ActorContextHolder.clear();
    }

    @Test
    void platformAdmin_passesAdminOnly() throws Exception {
        when(memberRepository.findById(7L)).thenReturn(member("PLATFORM_ADMIN", 1));
        assertTrue(interceptor.preHandle(loggedInRequest("7", "alice", "PLATFORM_ADMIN"),
                new MockHttpServletResponse(), handler("adminOnly")));
    }

    @Test
    void teamAdmin_passesScopedWrite_memberFails() throws Exception {
        TeamMember tm = new TeamMember();
        tm.setTeamId(1L);
        tm.setMemberId(7L);
        tm.setTeamRole("TEAM_ADMIN");
        when(memberRepository.findById(7L)).thenReturn(member("MEMBER", 1));
        when(teamMemberRepository.listByMember(7L)).thenReturn(List.of(tm));
        MockHttpServletRequest req = loggedInRequest("7", "alice", "MEMBER");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        assertTrue(interceptor.preHandle(req, resp, handler("adminOrTeamAdmin")));
        assertEquals(List.of(1L), ActorContextHolder.current().managedTeamIds(), "团队管理员的管辖团队应就位");
        interceptor.afterCompletion(req, resp, handler("adminOrTeamAdmin"), null);
        assertFalse(ActorContextHolder.isPresent(), "afterCompletion 应清理 ThreadLocal");

        // 普通成员（无 TEAM_ADMIN 归属）→ 403
        Member bob = member("MEMBER", 1);
        bob.setId(8L);
        when(memberRepository.findById(8L)).thenReturn(bob);
        when(teamMemberRepository.listByMember(8L)).thenReturn(List.of());
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> interceptor.preHandle(loggedInRequest("8", "bob", "MEMBER"),
                        new MockHttpServletResponse(), handler("adminOrTeamAdmin")));
        assertEquals("BIZ-4003", ex.getError().getCode());
    }

    @Test
    void readOnly_readAllowed_writeBlocked() throws Exception {
        when(memberRepository.findById(7L)).thenReturn(member("READ_ONLY", 1));
        when(teamMemberRepository.listByMember(7L)).thenReturn(List.of());
        assertTrue(interceptor.preHandle(loggedInRequest("7", "auditor", "READ_ONLY"),
                new MockHttpServletResponse(), handler("readOnlyAllowed")));
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> interceptor.preHandle(loggedInRequest("7", "auditor", "READ_ONLY"),
                        new MockHttpServletResponse(), handler("adminOnly")));
        assertEquals("BIZ-4003", ex.getError().getCode());
    }

    @Test
    void sessionWithoutGlobalRole_fallsBackToDb() throws Exception {
        // 存量会话（升级前签发，载荷无 globalRole）→ 兜底查库，不踢线（research D5）
        when(memberRepository.findById(7L)).thenReturn(member("PLATFORM_ADMIN", 1));
        assertTrue(interceptor.preHandle(loggedInRequest("7", "admin", null),
                new MockHttpServletResponse(), handler("adminOnly")));
    }

    @Test
    void noAnnotation_passesThrough() throws Exception {
        assertTrue(interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), handler("open")));
        assertTrue(interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object()));
    }

    @Test
    void anyMember_allowsPlainMember_playgroundCase() throws Exception {
        when(memberRepository.findById(9L)).thenReturn(member("MEMBER", 1));
        when(teamMemberRepository.listByMember(9L)).thenReturn(List.of());
        assertTrue(interceptor.preHandle(loggedInRequest("9", "carol", "MEMBER"),
                new MockHttpServletResponse(), handler("anyMember")));
    }

    @Test
    void disabledMember_rejected() throws Exception {
        when(memberRepository.findById(7L)).thenReturn(member("MEMBER", 0));
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> interceptor.preHandle(loggedInRequest("7", "alice", "MEMBER"),
                        new MockHttpServletResponse(), handler("anyMember")));
        assertEquals("BIZ-4002", ex.getError().getCode(), "停用成员会话应即时失效（FR-015）");
    }
}

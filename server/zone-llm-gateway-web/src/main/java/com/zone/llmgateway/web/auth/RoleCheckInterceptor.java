package com.zone.llmgateway.web.auth;

import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.service.service.ActorQueryService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.security.context.ZoneSecurityContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

/**
 * RBAC 拦截器（US3，注册于 suite 签名拦截器之后）：@RequireRole 类级/方法级（方法优先）。
 * 会话 → 名册成员（停用即时失效 FR-015）→ 全局角色（会话缺 globalRole 兜底查库——存量会话不踢线），
 * 团队管理员判定读成员团队归属；通过后 ActorContext 写入 ThreadLocal 暂存器供 service 范围校验，
 * afterCompletion 清理。未标注端点完全不受拦截（与 @ZoneSignCheck 语义一致）。
 */
public class RoleCheckInterceptor implements HandlerInterceptor {

    private final ActorQueryService actorQueryService;

    public RoleCheckInterceptor(ActorQueryService actorQueryService) {
        this.actorQueryService = actorQueryService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        RequireRole required = handlerMethod.getMethodAnnotation(RequireRole.class);
        if (required == null) {
            required = handlerMethod.getBeanType().getAnnotation(RequireRole.class);
        }
        if (required == null) {
            return true;
        }
        ActorContext actor = actorQueryService.resolve(ZoneSecurityContext.currentUser(AdminSession.class));
        if (!allowed(actor.globalRole(), actor.isTeamAdmin(), required.value())) {
            throw new ZoneBusinessException(BusinessError.FORBIDDEN, "当前角色无权限执行该操作");
        }
        ActorContextHolder.set(actor);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        ActorContextHolder.clear();
    }

    private boolean allowed(String globalRole, boolean teamAdmin, String[] requiredRoles) {
        Set<String> roles = Set.of(requiredRoles);
        if (ActorContext.MemberRoles.PLATFORM_ADMIN.equals(globalRole)) {
            return roles.contains(ActorContext.MemberRoles.PLATFORM_ADMIN);
        }
        if (ActorContext.MemberRoles.READ_ONLY.equals(globalRole)) {
            return roles.contains(ActorContext.MemberRoles.READ_ONLY);
        }
        if (ActorContext.MemberRoles.MEMBER.equals(globalRole)) {
            if (roles.contains(ActorContext.MemberRoles.MEMBER)) {
                return true;
            }
            return teamAdmin && roles.contains(ActorContext.MemberRoles.TEAM_ADMIN);
        }
        return false;
    }
}

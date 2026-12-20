package com.zone.llmgateway.service.manager;

import com.zone.llmgateway.domain.valueobject.ActorContext;

/**
 * 操作者上下文暂存器（ThreadLocal hold/clear；与退役 AuditContext 同款暂存语义——
 * manager 包语义裁决留任先例）：web RBAC 拦截器解析后写入，service 团队范围校验读取，
 * afterCompletion 清理防线程复用泄漏。非 Web 线程/未拦截路径 current() 返回 null。
 */
public final class ActorContextHolder {

    private static final ThreadLocal<ActorContext> HOLDER = new ThreadLocal<>();

    private ActorContextHolder() {
    }

    public static void set(ActorContext context) {
        HOLDER.set(context);
    }

    /** 当前操作者上下文；未拦截路径（系统任务/启动流程）返回 null——调用方按平台管理员语义旁路须谨慎，缺省应拒绝。 */
    public static ActorContext current() {
        return HOLDER.get();
    }

    public static boolean isPresent() {
        return HOLDER.get() != null;
    }

    public static void clear() {
        HOLDER.remove();
    }
}

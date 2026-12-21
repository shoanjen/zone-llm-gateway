package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.service.response.AdminMeRes;
import com.zone.llmgateway.domain.valueobject.AdminSession;

/**
 * 操作者上下文解析用例契约（US3）：web RBAC 拦截器的数据触达面（依赖倒置——
 * 接入层禁直连 domain 仓储，ArchUnit 规则 2）。停用成员即时失效（FR-015）、
 * 会话缺 globalRole 兜底查库（存量会话不踢线）、TEAM_ADMIN 管辖集合随上下文下发。
 */
public interface ActorQueryService {

    /**
     * 解析当前操作者上下文。
     *
     * @param session suite 会话主体（requireLogin 步写入）
     * @return 操作者上下文（含管辖团队集合）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 会话缺失/载荷非法/账号不存在或已停用（UNAUTHORIZED/BIZ-4002）
     */
    ActorContext resolve(AdminSession session);

    /**
     * 当前会话画像（/auth/me）：成员姓名/全局角色/团队归属（存量 uid/username 原形保留）。
     *
     * @param session suite 会话主体
     * @return 会话画像
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 会话缺失或成员不可用（UNAUTHORIZED/BIZ-4002）
     */
    AdminMeRes meProfile(AdminSession session);
}

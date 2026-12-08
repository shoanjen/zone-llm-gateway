package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.request.LoginCmd;
import com.zone.llmgateway.service.response.AdminMeRes;
import com.zone.llmgateway.service.response.LogoutRes;
import com.zone.llmgateway.service.response.LoginRes;

/**
 * AdminAuthAppService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface AdminAuthAppService {

    /**
     * 登录：IP 锁校验 + BCrypt 凭据验证 + 会话签发（单端互斥，签发即吊销旧令牌）。
     *
     * @param cmd 登录命令（账号/口令/客户端 IP）
     * @return 会话令牌与管理员名
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 连续失败触发 IP 锁（FORBIDDEN/BIZ-4003）或凭据错误（UNAUTHORIZED/BIZ-4002）
     */
    LoginRes login(LoginCmd cmd);

    /**
     * 登出：吊销当前会话令牌（Redis 可吊销会话即时失效）。
     *
     * @param token 会话令牌（Zone-Auth-Token 头解析值）
     * @return 吊销时间回执
     */
    LogoutRes logout(String token);

    /**
     * 强制下线：吊销某管理员全部在线会话（禁用/改密场景）。
     *
     * @param adminUserId 管理员 uid
     */
    void revokeAllSessions(Long adminUserId);

    /**
     * 当前会话信息（/auth/me；session 由接入层经 ZoneSecurityContext 门面读取后传入）。
     *
     * @param session 接入层解析出的会话身份
     * @return 管理员信息
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 会话为空（UNAUTHORIZED/BIZ-4002）
     */
    AdminMeRes currentSession(AdminSession session);
}

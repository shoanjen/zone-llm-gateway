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

    LoginRes login(LoginCmd cmd);

    LogoutRes logout(String token);

    void revokeAllSessions(Long adminUserId);

    /**
     * 当前会话信息（/auth/me；session 由接入层经 ZoneSecurityContext 门面读取后传入）。
     */
    AdminMeRes currentSession(AdminSession session);
}

package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.AdminUser;
import com.zone.llmgateway.domain.repository.AdminUserRepository;
import com.zone.llmgateway.service.request.AdminInitCmd;
import com.zone.llmgateway.service.service.FirstAdminAppService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

/**
 * 首管理员初始化用例实现：空表判定 → 密码配置检查 → 入参定界 → BCrypt 落库；
 * 多实例并发首启撞用户名唯一键按已创建处理（幂等）。
 */
@Service
@RequiredArgsConstructor
public class FirstAdminAppServiceImpl implements FirstAdminAppService {

    /** gw_admin_user.username 列宽（VARCHAR(32)）。 */
    private static final int USERNAME_MAX = 32;
    /** BCrypt 有效口令下界（字节）。 */
    private static final int PASSWORD_MIN_BYTES = 8;
    /** BCrypt 只取前 72 字节，超长拒绝而非静默截断。 */
    private static final int PASSWORD_MAX_BYTES = 72;

    private final AdminUserRepository adminUserRepository;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Override
    public boolean ensureFirstAdmin(AdminInitCmd cmd) {
        return guard("ensureFirstAdmin", () -> doEnsureFirstAdmin(cmd));
    }

    private boolean doEnsureFirstAdmin(AdminInitCmd cmd) {
        if (adminUserRepository.count() > 0) {
            return false;
        }
        String username = cmd.username() == null ? "" : cmd.username().trim();
        String password = cmd.password();
        if (password == null || password.isBlank()) {
            ZoneLog.warn("FirstAdminAppService", "ensureFirstAdmin",
                    "管理员表为空且未配置初始密码（环境变量 LLM_GW_ADMIN_PASSWORD），跳过创建");
            return false;
        }
        if (username.isEmpty()) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "管理员用户名必填");
        }
        if (username.length() > USERNAME_MAX) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "管理员用户名超长（最长 32 字符）");
        }
        int passwordBytes = password.getBytes(StandardCharsets.UTF_8).length;
        if (passwordBytes < PASSWORD_MIN_BYTES || passwordBytes > PASSWORD_MAX_BYTES) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "初始密码长度需在 8–72 字节之间");
        }
        AdminUser admin = new AdminUser();
        admin.setUsername(username);
        admin.setPasswordHash(encoder.encode(password));
        admin.setStatus(1);
        try {
            adminUserRepository.save(admin);
        } catch (DuplicateKeyException e) {
            // 多实例并发首启：用户名唯一键保证只建出一个，按已创建处理
            return false;
        }
        ZoneLog.info("FirstAdminAppService", "ensureFirstAdmin", "首管理员已创建: {}", username);
        return true;
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }
}

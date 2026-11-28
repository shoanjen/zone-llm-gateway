package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.entity.AuditLog;
import com.zone.llmgateway.domain.repository.AuditLogRepository;
import com.zone.llmgateway.service.request.AuditRecordCmd;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import com.zone.llmgateway.service.service.AuditAppService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 审计落库实现（FR-12）：命令对象装配领域实体，交由仓储持久化（createdAt 由实现侧补齐）。
 */
@Service
@RequiredArgsConstructor
public class AuditAppServiceImpl implements AuditAppService {

    private final AuditLogRepository auditLogRepository;

    @Override
    public void record(AuditRecordCmd cmd) {
        guardRun("record", () -> doRecord(cmd));
    }

    private void doRecord(AuditRecordCmd cmd) {
        AuditLog entry = new AuditLog();
        entry.setAdminUserId(cmd.adminUserId());
        entry.setUsername(cmd.username());
        entry.setAction(cmd.action());
        entry.setResourceType(cmd.resourceType());
        entry.setResourceId(cmd.resourceId());
        entry.setBeforeJson(cmd.beforeJson());
        entry.setAfterJson(cmd.afterJson());
        entry.setIp(cmd.ip());
        auditLogRepository.record(entry);
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }

    private void guardRun(String method, Runnable action) {
        guard(method, () -> {
            action.run();
            return null;
        });
    }
}

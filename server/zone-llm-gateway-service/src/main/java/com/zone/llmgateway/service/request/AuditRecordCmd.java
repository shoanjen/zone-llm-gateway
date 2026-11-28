package com.zone.llmgateway.service.request;

/**
 * 审计落库命令：操作者/动作/资源/前后快照/来源 IP（FR-12；快照已由切面脱敏）。
 */
public record AuditRecordCmd(
        Long adminUserId,
        String username,
        String action,
        String resourceType,
        String resourceId,
        String beforeJson,
        String afterJson,
        String ip) {
}

package com.zone.llmgateway.web.config;

import com.zone.llmgateway.service.service.AuditQueryService;
import com.zone.middleware.log.ZoneLog;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 审计保留期周期清理（批 4 US3 T020）：每日 03:30 批删超保留期条目（LIMIT 5000 循环；
 * retentionDays 下限 7 护栏在 AuditQueryService.purgeExpired 内裁决）。DirectorySyncJob 同款调度模式。
 */
@Component
public class AuditRetentionJob {

    private final AuditQueryService auditQueryService;

    public AuditRetentionJob(AuditQueryService auditQueryService) {
        this.auditQueryService = auditQueryService;
    }

    /** 每日 03:30 保留期清理（错峰；结果由 service 留痕，0 条静默）。 */
    @Scheduled(cron = "0 30 3 * * *")
    public void purge() {
        long n = auditQueryService.purgeExpired();
        ZoneLog.info("AuditRetentionJob", "purge", "保留期清理条数={}", n);
    }
}

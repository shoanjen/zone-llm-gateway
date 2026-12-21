package com.zone.llmgateway.web.config;

import com.zone.llmgateway.service.response.SyncRunRes;
import com.zone.llmgateway.service.service.DirectorySyncService;
import com.zone.middleware.log.ZoneLog;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 通讯录同步周期调度（US6）：每分钟触发一次到期检查，逐源同步逻辑收口在
 * DirectorySyncService.syncDueSources（web 层不触仓储/实体，依赖倒置）。AggregationService 同款 Spring 调度模式。
 */
@Component
public class DirectorySyncJob {

    private final DirectorySyncService directorySyncService;

    public DirectorySyncJob(DirectorySyncService directorySyncService) {
        this.directorySyncService = directorySyncService;
    }

    /** 每分钟检查一次到期同步（间隔粒度=分钟，最小间隔 1 分钟）。 */
    @Scheduled(fixedDelay = 60_000)
    public void tick() {
        List<SyncRunRes> executed = directorySyncService.syncDueSources();
        for (SyncRunRes res : executed) {
            ZoneLog.info("DirectorySyncJob", "tick", "周期同步完成 {}: {} (部门+{}/-{} 成员+{}/改{}/-{} 密钥-{})",
                    res.sourceType(), res.status(), res.deptAdded(), res.deptDisabled(),
                    res.memberAdded(), res.memberUpdated(), res.memberDisabled(), res.keysDisabled());
        }
    }
}

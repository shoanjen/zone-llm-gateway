package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.service.request.StartupInitCmd;
import com.zone.llmgateway.service.service.DemoSeedAppService;
import com.zone.llmgateway.service.service.FirstAdminAppService;
import com.zone.llmgateway.service.service.PlaygroundSeedAppService;
import com.zone.llmgateway.service.service.StartupOrchestrationService;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import org.springframework.stereotype.Service;

/**
 * 启动编排实现：首管理员 → Playground 基础种子 →（开关开）演示数据，顺序固定；
 * 各步自身幂等（已有管理员/已有种子/已有 demo- 厂商均跳过）。
 */
@Service
public class StartupOrchestrationServiceImpl implements StartupOrchestrationService {

    private final FirstAdminAppService firstAdminAppService;
    private final PlaygroundSeedAppService playgroundSeedAppService;
    private final DemoSeedAppService demoSeedAppService;

    public StartupOrchestrationServiceImpl(FirstAdminAppService firstAdminAppService,
                                           PlaygroundSeedAppService playgroundSeedAppService,
                                           DemoSeedAppService demoSeedAppService) {
        this.firstAdminAppService = firstAdminAppService;
        this.playgroundSeedAppService = playgroundSeedAppService;
        this.demoSeedAppService = demoSeedAppService;
    }

    @Override
    public void orchestrate(StartupInitCmd cmd) {
        guard("orchestrate", () -> doOrchestrate(cmd));
    }

    private Void doOrchestrate(StartupInitCmd cmd) {
        firstAdminAppService.ensureFirstAdmin(cmd.adminCmd());
        playgroundSeedAppService.ensurePlaygroundApp();
        if (cmd.demoSeed()) {
            demoSeedAppService.importDemo();
        }
        ZoneLog.info("StartupOrchestrationService", "orchestrate",
                "启动初始化编排完成（首管理员/Playground 种子/演示数据按需执行）");
        return null;
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（禁吞破坏状态一致性）。 */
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
}

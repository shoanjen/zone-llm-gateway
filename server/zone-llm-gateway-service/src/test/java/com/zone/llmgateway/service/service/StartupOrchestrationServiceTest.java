package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.AdminInitCmd;
import com.zone.llmgateway.service.request.StartupInitCmd;
import com.zone.llmgateway.service.service.impl.StartupOrchestrationServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 启动编排用例测试：固定顺序 首管理员 → Playground 种子 →（开关开）演示数据；关闭则跳过演示导入。
 */
class StartupOrchestrationServiceTest {

    private final FirstAdminAppService firstAdmin = mock(FirstAdminAppService.class);
    private final PlaygroundSeedAppService playgroundSeed = mock(PlaygroundSeedAppService.class);
    private final DemoSeedAppService demoSeed = mock(DemoSeedAppService.class);
    private final StartupOrchestrationService svc =
            new StartupOrchestrationServiceImpl(firstAdmin, playgroundSeed, demoSeed);

    @Test
    void orchestrate_demoSeedOn_shouldRunAllStepsInFixedOrder() {
        svc.orchestrate(new StartupInitCmd("admin", "pass-12345", true));

        InOrder order = inOrder(firstAdmin, playgroundSeed, demoSeed);
        order.verify(firstAdmin).ensureFirstAdmin(any(AdminInitCmd.class));
        order.verify(playgroundSeed).ensurePlaygroundApp();
        order.verify(demoSeed).importDemo();
    }

    @Test
    void orchestrate_demoSeedOff_shouldSkipDemoImport() {
        svc.orchestrate(new StartupInitCmd("admin", "pass-12345", false));

        verify(firstAdmin).ensureFirstAdmin(any(AdminInitCmd.class));
        verify(playgroundSeed).ensurePlaygroundApp();
        verify(demoSeed, never()).importDemo();
    }
}

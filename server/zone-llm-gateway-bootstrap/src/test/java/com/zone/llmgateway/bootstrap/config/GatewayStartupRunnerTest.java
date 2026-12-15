package com.zone.llmgateway.bootstrap.config;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.service.request.AdminInitCmd;
import com.zone.llmgateway.service.service.DemoSeedAppService;
import com.zone.llmgateway.service.service.FirstAdminAppService;
import com.zone.llmgateway.service.service.PlaygroundSeedAppService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 启动流程顺序测试：主密钥守卫 → 首管理员 → 基础种子 → 演示数据；
 * 环境变量优先、为空回退 GatewayProperties（与 LLM_GW_MASTER_KEY 同机制）。
 */
class GatewayStartupRunnerTest {

    private final FirstAdminAppService firstAdmin = mock(FirstAdminAppService.class);
    private final PlaygroundSeedAppService playgroundSeed = mock(PlaygroundSeedAppService.class);
    private final DemoSeedAppService demoSeed = mock(DemoSeedAppService.class);
    private final GatewayProperties props = new GatewayProperties();
    private String demoSeedEnv;
    private GatewayStartupRunner runner;

    @BeforeEach
    void setUp() {
        demoSeedEnv = null;
        runner = new GatewayStartupRunner(props, firstAdmin, playgroundSeed, demoSeed) {
            @Override
            protected String env(String name) {
                return switch (name) {
                    case "LLM_GW_ADMIN_USERNAME" -> "boot-admin";
                    case "LLM_GW_ADMIN_PASSWORD" -> "boot-pass-123";
                    case "LLM_GW_DEMO_SEED" -> demoSeedEnv;
                    default -> null;
                };
            }
        };
    }

    @Test
    void run_shouldExecuteInFixedOrder() {
        props.getSecurity().setRequireMasterKey(false);
        runner.run(null);
        InOrder order = inOrder(firstAdmin, playgroundSeed, demoSeed);
        order.verify(firstAdmin).ensureFirstAdmin(new AdminInitCmd("boot-admin", "boot-pass-123"));
        order.verify(playgroundSeed).ensurePlaygroundApp();
        order.verify(demoSeed, never()).importDemo();
    }

    @Test
    void demoSeedEnabled_shouldImportLast() {
        props.getSecurity().setRequireMasterKey(false);
        demoSeedEnv = "true";
        runner.run(null);
        InOrder order = inOrder(firstAdmin, playgroundSeed, demoSeed);
        order.verify(firstAdmin).ensureFirstAdmin(any());
        order.verify(playgroundSeed).ensurePlaygroundApp();
        order.verify(demoSeed).importDemo();
    }

    @Test
    void envBlank_shouldFallBackToConfiguredProps() {
        GatewayStartupRunner fallbackRunner = new GatewayStartupRunner(props, firstAdmin, playgroundSeed, demoSeed) {
            @Override
            protected String env(String name) {
                return "";
            }
        };
        props.setAdminUsername("yml-admin");
        props.setAdminPassword("yml-pass-123");
        fallbackRunner.run(null);
        verify(firstAdmin).ensureFirstAdmin(new AdminInitCmd("yml-admin", "yml-pass-123"));
    }

    @Test
    void requiredMasterKeyMissing_shouldFailStartupNamingTheEnv() {
        props.getSecurity().setRequireMasterKey(true);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> runner.run(null));
        assertTrue(e.getMessage().contains("LLM_GW_MASTER_KEY"));
        verifyNoInteractions(firstAdmin, playgroundSeed, demoSeed);
    }
}

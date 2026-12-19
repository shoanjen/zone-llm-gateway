package com.zone.llmgateway.web.config;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.service.request.StartupInitCmd;
import com.zone.llmgateway.service.service.StartupOrchestrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 启动流程测试（适配层）：主密钥守卫先行、环境变量优先并回退 yml、演示开关透传、编排服务单点收口。
 */
class GatewayStartupRunnerTest {

    private final StartupOrchestrationService orchestration = org.mockito.Mockito.mock(StartupOrchestrationService.class);
    private final GatewayProperties props = new GatewayProperties();
    private String demoSeedEnv;
    private GatewayStartupRunner runner;

    @BeforeEach
    void setUp() {
        demoSeedEnv = null;
        runner = new GatewayStartupRunner(props, orchestration) {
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
    void run_shouldGuardThenOrchestrateWithEnvValues() {
        props.getSecurity().setRequireMasterKey(false);
        runner.run(null);
        ArgumentCaptor<StartupInitCmd> cap = ArgumentCaptor.forClass(StartupInitCmd.class);
        verify(orchestration).orchestrate(cap.capture());
        assertEquals("boot-admin", cap.getValue().adminUsername());
        assertEquals("boot-pass-123", cap.getValue().adminPassword());
        assertFalse(cap.getValue().demoSeed());
    }

    @Test
    void demoSeedEnabled_shouldPassThroughToOrchestration() {
        props.getSecurity().setRequireMasterKey(false);
        demoSeedEnv = "true";
        runner.run(null);
        ArgumentCaptor<StartupInitCmd> cap = ArgumentCaptor.forClass(StartupInitCmd.class);
        verify(orchestration).orchestrate(cap.capture());
        assertTrue(cap.getValue().demoSeed());
    }

    @Test
    void envBlank_shouldFallBackToConfiguredProps() {
        GatewayStartupRunner fallbackRunner = new GatewayStartupRunner(props, orchestration) {
            @Override
            protected String env(String name) {
                return "";
            }
        };
        props.setAdminUsername("yml-admin");
        props.setAdminPassword("yml-pass-123");
        fallbackRunner.run(null);
        ArgumentCaptor<StartupInitCmd> cap = ArgumentCaptor.forClass(StartupInitCmd.class);
        verify(orchestration).orchestrate(cap.capture());
        assertEquals("yml-admin", cap.getValue().adminUsername());
        assertEquals("yml-pass-123", cap.getValue().adminPassword());
    }

    @Test
    void requiredMasterKeyMissing_shouldFailStartupNamingTheEnv() {
        props.getSecurity().setRequireMasterKey(true);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> runner.run(null));
        assertTrue(e.getMessage().contains("LLM_GW_MASTER_KEY"));
        verifyNoInteractions(orchestration);
    }
}

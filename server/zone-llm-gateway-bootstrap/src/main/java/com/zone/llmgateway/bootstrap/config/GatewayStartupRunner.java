package com.zone.llmgateway.bootstrap.config;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.common.util.AesGcm;
import com.zone.llmgateway.service.request.AdminInitCmd;
import com.zone.llmgateway.service.service.DemoSeedAppService;
import com.zone.llmgateway.service.service.FirstAdminAppService;
import com.zone.llmgateway.service.service.PlaygroundSeedAppService;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动流程（组合根）：主密钥守卫 → 首管理员初始化 → Playground 基础种子 → 演示数据导入，顺序固定。
 * 环境变量优先（LLM_GW_ADMIN_USERNAME / LLM_GW_ADMIN_PASSWORD / LLM_GW_DEMO_SEED，与既有
 * LLM_GW_MASTER_KEY 同为 System.getenv 机制），未设或为空回退 GatewayProperties 同名键。
 */
@Component
@RequiredArgsConstructor
public class GatewayStartupRunner implements ApplicationRunner {

    private final GatewayProperties props;
    private final FirstAdminAppService firstAdminAppService;
    private final PlaygroundSeedAppService playgroundSeedAppService;
    private final DemoSeedAppService demoSeedAppService;

    @Override
    public void run(ApplicationArguments args) {
        requireMasterKeyIfConfigured();
        firstAdminAppService.ensureFirstAdmin(new AdminInitCmd(
                firstNonBlank(env("LLM_GW_ADMIN_USERNAME"), props.getAdminUsername()),
                firstNonBlank(env("LLM_GW_ADMIN_PASSWORD"), props.getAdminPassword())));
        playgroundSeedAppService.ensurePlaygroundApp();
        if (demoSeedEnabled()) {
            demoSeedAppService.importDemo();
        }
        ZoneLog.info("GatewayStartupRunner", "run", "启动初始化完成（首管理员/Playground 种子/演示数据按需执行）");
    }

    /**
     * 环境变量读取钩子（测试以匿名子类覆写注入；默认走进程环境）。
     *
     * @param name 环境变量名
     * @return 值或 null
     */
    protected String env(String name) {
        return System.getenv(name);
    }

    /**
     * 主密钥守卫：开关打开而环境变量缺失 → 启动失败（prod fail-fast，消息点名环境变量）。
     */
    private void requireMasterKeyIfConfigured() {
        if (!props.getSecurity().isRequireMasterKey()) {
            return;
        }
        String key = env(AesGcm.MASTER_KEY_ENV);
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("主密钥未配置：请设置环境变量 LLM_GW_MASTER_KEY"
                    + "（加密渠道凭据用，首次设置后不可更换）");
        }
    }

    /**
     * 演示数据开关：环境变量 LLM_GW_DEMO_SEED 未设/为空回退 yml 键 llm-gateway.demo-seed。
     */
    private boolean demoSeedEnabled() {
        String value = env("LLM_GW_DEMO_SEED");
        if (value != null && !value.isBlank()) {
            return Boolean.parseBoolean(value.trim());
        }
        return props.isDemoSeed();
    }

    private String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback;
        }
        return null;
    }
}

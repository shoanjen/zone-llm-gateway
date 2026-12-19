package com.zone.llmgateway.web.config;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.common.util.AesGcm;
import com.zone.llmgateway.service.request.StartupInitCmd;
import com.zone.llmgateway.service.service.StartupOrchestrationService;
import com.zone.middleware.log.ZoneLog;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动流程：主密钥守卫 →（经应用层编排服务）首管理员初始化 → Playground 基础种子 → 演示数据导入。
 * 落 web 适配层——分层守护（ArchUnit 规则 6）下应用层只可被适配层访问，装配根 bootstrap 不属任何层、
 * 不可触应用服务（批 1 干净构建实证，故由 bootstrap.config 迁入本包）；各应用服务经
 * StartupOrchestrationService 单点收口，本类只解析环境变量/配置与守卫。
 * 环境变量优先（LLM_GW_ADMIN_USERNAME / LLM_GW_ADMIN_PASSWORD / LLM_GW_DEMO_SEED，与既有
 * LLM_GW_MASTER_KEY 同为 System.getenv 机制），未设或为空回退 GatewayProperties 同名键。
 */
@Component
public class GatewayStartupRunner implements ApplicationRunner {

    private final GatewayProperties props;
    private final StartupOrchestrationService startupOrchestrationService;

    public GatewayStartupRunner(GatewayProperties props, StartupOrchestrationService startupOrchestrationService) {
        this.props = props;
        this.startupOrchestrationService = startupOrchestrationService;
    }

    @Override
    public void run(ApplicationArguments args) {
        requireMasterKeyIfConfigured();
        startupOrchestrationService.orchestrate(new StartupInitCmd(
                firstNonBlank(env("LLM_GW_ADMIN_USERNAME"), props.getAdminUsername()),
                firstNonBlank(env("LLM_GW_ADMIN_PASSWORD"), props.getAdminPassword()),
                demoSeedEnabled()));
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
        ZoneLog.info("GatewayStartupRunner", "run", "主密钥守卫通过（require-master-key 开启）");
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

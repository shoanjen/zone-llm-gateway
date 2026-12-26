package com.zone.llmgateway.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 治理参数（对齐 docs/02 §11 application.yml）。
 */
@Data
@ConfigurationProperties(prefix = "llm-gateway")
public class GatewayProperties {

    private DataPlane dataPlane = new DataPlane();
    private Admin admin = new Admin();
    private Cors cors = new Cors();
    private Failover failover = new Failover();
    private RateLimit ratelimit = new RateLimit();
    private Metering metering = new Metering();
    private Audit audit = new Audit();
    private Platform platform = new Platform();
    private Playground playground = new Playground();
    private Security security = new Security();
    private Console console = new Console();
    /**
     * 凭据文件 绝对路径（start.sh 传入；未配置则禁用厂商 API Key 写入与凭据回退读取）
     */
    private String envFile = "";

    /**
     * 首管理员初始化用户名（环境变量 LLM_GW_ADMIN_USERNAME 未设时回退此值）
     */
    private String adminUsername = "admin";

    /**
     * 首管理员初始化密码（环境变量 LLM_GW_ADMIN_PASSWORD 未设时回退此值；空 = 表为空时不创建）
     */
    private String adminPassword = "";

    /**
     * 启动时导入演示数据（环境变量 LLM_GW_DEMO_SEED 未设时回退此值；demo- 前缀、mock 上游零外部请求）
     */
    private boolean demoSeed = false;

    @Data
    public static class DataPlane {
        private String pathPrefix = "/v1";
        private boolean logSummary = true;
        private int summaryMaxBytes = 2048;
        /**
         * 接入代码示例展示的对外地址（/api/admin/v1/apps/{id}/code-samples 片段；
         * 对外暴露域名/端口的部署按需覆盖，缺省本机 8215）
         */
        private String publicBaseUrl = "http://localhost:8215/v1";
    }

    /**
     * 控制台运行时配置下发（GET /api/console/v1/config）：控制台启动时拉取一次。
     */
    @Data
    public static class Console {
        /**
         * 日志平台检索台地址（控制台「失败请求检索」卡片外链；空 = 不显示该卡片）
         */
        private String logPlatformUrl = "";
    }

    /**
     * 安全启动守卫（键面 llm-gateway.security）。
     */
    @Data
    public static class Security {
        /**
         * true 时启动要求环境变量 LLM_GW_MASTER_KEY 已配置，缺失即启动失败（prod fail-fast）
         */
        private boolean requireMasterKey = false;
    }

    @Data
    public static class Admin {
        private String pathPrefix = "/api/admin/v1";   // 版本化（Controller 路径规范第 3 条）
    }

    @Data
    public static class Cors {
        /**
         * 管理面 CORS 白名单兜底默认值（Nacos zone-llm-gateway.json 动态覆盖，免重启热更；
         * 运行期白名单经 domain CorsPolicyProvider 供 web CorsFilter 读取，见 NacosCorsPolicyHolder）
         */
        private java.util.List<String> allowedOrigins = java.util.List.of(
                "http://localhost:5209", "http://127.0.0.1:5209",
                "http://localhost:5210", "http://127.0.0.1:5210");
    }

    @Data
    public static class Failover {
        private int maxCandidates = 3;
        private int connectTimeoutMs = 5000;
        private int responseTimeoutMs = 120000;
        /**
         * 渠道失败拉黑 TTL（秒）
         */
        private int blacklistTtlSec = 60;
        /**
         * 402 连续 N 次触发长拉黑
         */
        private int balanceFailThreshold = 3;
        private int balanceFailBlacklistSec = 600;
        /**
         * 1min 窗口失败率阈值（滑动窗口熔断）
         */
        private double healthFailRate = 0.5;
        private int healthMinSamples = 5;
        /**
         * 流式相邻两帧（含首帧）最大间隔 ms
         */
        private int streamIdleTimeoutMs = 30000;
    }

    @Data
    public static class RateLimit {
        private int defaultQpm = 60;
        private int defaultConcurrency = 10;
    }

    @Data
    public static class Metering {
        private boolean estimateFallback = true;
        private int batchSize = 100;
        private long flushIntervalMs = 1000;
        /**
         * 失败访问行每实例每秒发射上限（固定窗口，不跨秒累积；超出丢弃并计数；0 = 不发射失败行）。
         * 失败洪峰下保证计费行与平台日志通道不被挤占
         */
        private int rejectLinesPerSecond = 200;
    }

    /**
     * 管理操作审计（批 4，data-model §2；Metering 同构）：切面常开、落库可关（enabled=false 仅计数丢弃）
     */
    @Data
    public static class Audit {
        /** 关=切面仍投递但仅计数丢弃，不落库（离线/排障位） */
        private boolean enabled = true;
        /** 保留期天数（下限 7 防误设 0 即清空；Retention Job 用） */
        private int retentionDays = 180;
        /** 内存有界队列容量（满即丢弃计数） */
        private int queueCapacity = 2000;
        /** 微批大小 */
        private int batchSize = 100;
        /** 发射间隔 ms */
        private long flushIntervalMs = 1000;
        /** 摘要截断上限字符（超限附 _truncated:true） */
        private int summaryMaxChars = 2000;
    }

    @Data
    public static class Platform {
        /**
         * 平台耦合总开关：夜间重算（AggregationService）等对 zone-log-platform 的依赖项受控；
         * 默认关——未接日志平台的部署不执行不报错，dev/test 与接平台的部署显式打开
         */
        private boolean enabled = false;
        /**
         * zone-log-platform CH HTTP 端点（夜间聚合纠偏查询；总纲第三节共享服务）
         */
        private String chHttpUrl = "http://127.0.0.1:4703";
        private String chUser = "default";
        /**
         * 凭据读凭据文件 CLICKHOUSE_PASSWORD（yml env 引用；无字面回退）
         */
        private String chPassword = "";
    }

    @Data
    public static class Playground {
        private String appCode = "playground";
    }
}

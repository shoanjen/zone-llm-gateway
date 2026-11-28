package com.zone.llmgateway.infrastructure.config;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.nacos.api.NacosFactory;
import com.alibaba.nacos.api.PropertyKeyConst;
import com.alibaba.nacos.api.config.ConfigService;
import com.alibaba.nacos.api.config.listener.AbstractListener;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.gateway.CorsPolicyProvider;
import com.zone.middleware.common.util.JsonUtil;
import com.zone.middleware.log.ZoneLog;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Nacos 动态 CORS 白名单持有者（introduce-nacos-config-center）：
 * 初值取 GatewayProperties 兜底键（本地 yml，fail-safe），随后经 Nacos 推送整表原子替换；
 * 载荷形如 {"cors":{"allowedOrigins":[...]}}，由 fastjson2（JsonUtil 收口）显式解析。
 * 空载荷/解析失败/空列表一律保持现值（规格 config-center：不回退为空、不放行所有来源）。
 *
 * <p>连接方式为 Holder 自管 ConfigService（裸 nacos-client API，凭据经 PropertyKeyConst 确定性传入）：
 * spring-alibaba-nacos-config 2023.0.3.3 GA 的属性组装未把 spring.nacos.config.username/password
 * 传进客户端（docs/next 特性），故不走 NacosConfigManager/spring.config.import 通道（design.md 已登记该降级）。</p>
 */
@Component
public class NacosCorsPolicyHolder implements CorsPolicyProvider {

    static final String DATA_ID = "zone-llm-gateway.json";
    static final String GROUP = "ZONE_LLM_GATEWAY";
    private static final long READ_TIMEOUT_MS = 5000L;
    private static final long RETRY_DELAY_SEC = 10L;

    private final GatewayProperties gatewayProperties;
    private final String serverAddr;
    private final String username;
    private final String password;
    private final AtomicReference<List<String>> origins = new AtomicReference<>(List.of());
    private final AbstractListener listener = new AbstractListener() {
        @Override
        public void receiveConfigInfo(String configInfo) {
            apply(configInfo);
        }
    };

    private ConfigService configService;
    private boolean subscribed;
    private ScheduledExecutorService retryExecutor;

    public NacosCorsPolicyHolder(GatewayProperties gatewayProperties,
                                 @Value("${spring.nacos.config.server-addr:127.0.0.1:8848}") String serverAddr,
                                 @Value("${spring.nacos.config.username:}") String username,
                                 @Value("${spring.nacos.config.password:}") String password) {
        this.gatewayProperties = gatewayProperties;
        this.serverAddr = serverAddr;
        this.username = username;
        this.password = password;
    }

    /**
     * 初始值 = 本地兜底键；随后 getConfigAndSignListener 注册监听并立即回调当前配置（initNotify 语义）。
     * 未配置 server-addr 或连接失败均不抛出——沿用本地兜底（fail-safe 不阻塞启动），
     * 连接失败转后台自愈重试（nacos-client 重连后不会重推现值，须客户端主动重拉初值）。
     */
    @PostConstruct
    void subscribe() {
        origins.set(List.copyOf(gatewayProperties.getCors().getAllowedOrigins()));
        if (serverAddr == null || serverAddr.isBlank()) {
            ZoneLog.warn("NacosCorsPolicyHolder", "subscribe", "spring.nacos.config.server-addr 未配置，CORS 使用本地兜底白名单");
            return;
        }
        try {
            ensureSubscribed();
        } catch (Exception e) {
            ZoneLog.warn("NacosCorsPolicyHolder", "subscribe", "Nacos CORS 配置订阅失败，沿用本地兜底白名单并转入后台重试: {}", e.getMessage());
            scheduleResubscribe();
        }
    }

    private synchronized void ensureSubscribed() throws Exception {
        if (subscribed) {
            return;
        }
        if (configService == null) {
            Properties properties = new Properties();
            properties.setProperty(PropertyKeyConst.SERVER_ADDR, serverAddr);
            if (username != null && !username.isBlank()) {
                properties.setProperty(PropertyKeyConst.USERNAME, username);
            }
            if (password != null && !password.isBlank()) {
                properties.setProperty(PropertyKeyConst.PASSWORD, password);
            }
            configService = NacosFactory.createConfigService(properties);
        }
        String config = configService.getConfigAndSignListener(DATA_ID, GROUP, READ_TIMEOUT_MS, listener);
        apply(config);
        subscribed = true;
    }

    /**
     * 初次订阅失败后的自愈重试（10s 间隔）：Nacos 恢复后主动重拉初值完成回切，成功即停。
     */
    private synchronized void scheduleResubscribe() {
        if (retryExecutor != null && !retryExecutor.isShutdown()) {
            return;
        }
        retryExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "nacos-cors-resubscribe");
            thread.setDaemon(true);
            return thread;
        });
        retryExecutor.scheduleWithFixedDelay(() -> {
            try {
                ensureSubscribed();
                ScheduledExecutorService done = retryExecutor;
                retryExecutor = null;
                if (done != null) {
                    done.shutdownNow();
                }
            } catch (Exception ignored) {
                // Nacos 仍不可达：保持兜底，等待下次重试
            }
        }, RETRY_DELAY_SEC, RETRY_DELAY_SEC, TimeUnit.SECONDS);
    }

    @PreDestroy
    void shutdown() {
        if (retryExecutor != null) {
            retryExecutor.shutdownNow();
        }
    }

    @Override
    public List<String> allowedOrigins() {
        return origins.get();
    }

    /**
     * 应用一次推送载荷；无效载荷（空/坏 JSON/空列表）保持现值并告警。
     */
    synchronized void apply(String content) {
        if (content == null || content.isBlank()) {
            ZoneLog.warn("NacosCorsPolicyHolder", "apply", "Nacos CORS 白名单载荷为空，保持现值");
            return;
        }
        try {
            JSONObject root = JsonUtil.fromJson(content, JSONObject.class);
            JSONObject cors = root == null ? null : root.getJSONObject("cors");
            JSONArray arr = cors == null ? null : cors.getJSONArray("allowedOrigins");
            if (arr == null || arr.isEmpty()) {
                ZoneLog.warn("NacosCorsPolicyHolder", "apply", "Nacos CORS 白名单载荷缺 allowedOrigins 或为空列表，保持现值");
                return;
            }
            List<String> next = arr.stream()
                    .map(String::valueOf)
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
            if (next.isEmpty()) {
                ZoneLog.warn("NacosCorsPolicyHolder", "apply", "Nacos CORS 白名单清洗后为空，保持现值");
                return;
            }
            origins.set(List.copyOf(next));
            ZoneLog.info("NacosCorsPolicyHolder", "apply", "CORS 白名单已热更: {}", next);
        } catch (Exception e) {
            ZoneLog.warn("NacosCorsPolicyHolder", "apply", "Nacos CORS 白名单解析失败，保持现值: {}", e.getMessage());
        }
    }
}

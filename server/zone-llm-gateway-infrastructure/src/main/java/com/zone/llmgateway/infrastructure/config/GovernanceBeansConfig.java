package com.zone.llmgateway.infrastructure.config;

import com.zone.llmgateway.domain.service.ConcurrencyLimiter;
import com.zone.llmgateway.domain.service.MeterWindow;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 纯领域治理组件的 Bean 注册（无框架注解的领域服务）：
 * 并发限制器与实时监控窗口为进程内单例状态。
 */
@Configuration
public class GovernanceBeansConfig {

    @Bean
    public ConcurrencyLimiter concurrencyLimiter() {
        return new ConcurrencyLimiter();
    }

    @Bean
    public MeterWindow meterWindow() {
        return new MeterWindow();
    }
}

package com.zone.llmgateway.web.config;

import com.github.xiaoymin.knife4j.spring.configuration.Knife4jProperties;
import com.github.xiaoymin.knife4j.spring.extension.Knife4jJakartaOperationCustomizer;
import com.github.xiaoymin.knife4j.spring.filter.JakartaProductionSecurityFilter;
import com.github.xiaoymin.knife4j.extend.filter.basic.JakartaServletSecurityBasicAuthFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Knife4j 4.5.0 × springdoc 2.8.6 兼容装配（dev）。
 * <p>背景：knife4j 4.5.0 的 {@code Knife4jAutoConfiguration} 中 knife4jOpenApiCustomizer 调用
 * springdoc ≥2.7 已重构的 {@code SpringDocConfigProperties.getGroupConfigs()}（NoSuchMethodError，
 * 仅分组排序增强功能）；而原传递的 springdoc 2.3.0 又与 Boot 3.5.6（Spring 6.2）不兼容——
 * 故 dev yml 排除该自动配置后，此处以 knife4j 自身类重注册其余三个健康 Bean
 * （basic 认证过滤 / 生产环境文档盾 / 操作定制器，均只依赖 springdoc 公共 API 或不依赖 springdoc）。
 * <p>test/prod 由 knife4j.enable=false 使本配置整体退位（与旧自动配置生效条件一致）。
 */
@Configuration
@ConditionalOnProperty(name = "knife4j.enable", havingValue = "true")
@EnableConfigurationProperties(Knife4jProperties.class)
public class Knife4jCompatConfig {

    /**
     * basic 认证过滤（/doc.html、/v3/api-docs/** 等 include 路径；凭据取 knife4j.basic.*）。
     *
     * @param properties knife4j 配置（enable/basic.username/basic.password/basic.include）
     * @return basic 认证过滤器
     */
    @Bean
    public JakartaServletSecurityBasicAuthFilter securityBasicAuthFilter(Knife4jProperties properties) {
        JakartaServletSecurityBasicAuthFilter filter = new JakartaServletSecurityBasicAuthFilter();
        filter.setEnableBasicAuth(properties.getBasic().isEnable());
        filter.setUserName(properties.getBasic().getUsername());
        filter.setPassword(properties.getBasic().getPassword());
        filter.setInclude(properties.getBasic().getInclude());
        return filter;
    }

    /**
     * 生产环境文档盾（production=true 时对文档端点明确拒绝；prod 由 yml 开启 production，本配置彼时已退位）。
     *
     * @param production knife4j.production 开关
     * @return 生产文档盾过滤器
     */
    @Bean
    public JakartaProductionSecurityFilter productionSecurityFilter(
            @Value("${knife4j.production:false}") boolean production) {
        return new JakartaProductionSecurityFilter(production);
    }

    /**
     * 操作定制器（knife4j UI 增强注解解析；仅依赖 springdoc 公共 API，与 2.8.6 兼容）。
     *
     * @return 操作定制器
     */
    @Bean
    public Knife4jJakartaOperationCustomizer knife4jJakartaOperationCustomizer() {
        return new Knife4jJakartaOperationCustomizer();
    }
}

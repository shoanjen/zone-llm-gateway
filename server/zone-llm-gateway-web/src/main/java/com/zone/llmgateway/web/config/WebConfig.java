package com.zone.llmgateway.web.config;

import com.alibaba.fastjson2.JSONReader;
import com.alibaba.fastjson2.JSONWriter;
import com.alibaba.fastjson2.support.config.FastJsonConfig;
import com.alibaba.fastjson2.support.spring6.http.converter.FastJsonHttpMessageConverter;
import com.zone.llmgateway.domain.gateway.CorsPolicyProvider;
import com.zone.llmgateway.service.service.ActorQueryService;
import com.zone.llmgateway.web.auth.RoleCheckInterceptor;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Web MVC 装配：fastjson2 替换默认转换器（总纲 9.1，业务代码禁 jackson）+ 管理面动态 CORS。
 * CORS 白名单经 domain CorsPolicyProvider（Nacos 推送热更，introduce-nacos-config-center）：
 * CorsFilter 仅注册 /api/* 且 per-request 从 provider 取整表快照——addCorsMappings 启动期
 * 烘焙进 HandlerMapping 无法热更，已退役；数据面 /v1 不经过本过滤器=无 CORS（docs/02 基线）。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final ActorQueryService actorQueryService;

    public WebConfig(ActorQueryService actorQueryService) {
        this.actorQueryService = actorQueryService;
    }

    /**
     * RBAC 角色拦截器（US3）：Bean 暴露供装配/测试复用；addInterceptors 挂 /api/admin/**
     * 且 order=1（suite 签名/登录链之后执行）；未标注 @RequireRole 的端点不受拦截。
     */
    @Bean
    public RoleCheckInterceptor roleCheckInterceptor() {
        return new RoleCheckInterceptor(actorQueryService);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(roleCheckInterceptor())
                .addPathPatterns("/api/admin/**")
                .order(1);
    }

    @Override
    public void configureMessageConverters(List<HttpMessageConverter<?>> converters) {
        FastJsonHttpMessageConverter converter = new FastJsonHttpMessageConverter();
        FastJsonConfig config = new FastJsonConfig();
        config.setCharset(StandardCharsets.UTF_8);
        config.setReaderFeatures(JSONReader.Feature.SupportSmartMatch);
        config.setWriterFeatures(
                JSONWriter.Feature.WriteMapNullValue,
                JSONWriter.Feature.WriteNullListAsEmpty,
                JSONWriter.Feature.BrowserCompatible);
        converter.setFastJsonConfig(config);
        converter.setSupportedMediaTypes(List.of(
                MediaType.APPLICATION_JSON,
                new MediaType("application", "*+json")));
        // 置顶，优先于框架默认转换器
        converters.add(0, converter);
    }

    /**
     * 管理面 CORS 过滤器：仅挂 /api/*，预检/放行语义交 Spring DefaultCorsProcessor
     * （拒绝=403 Invalid CORS request，与旧 addCorsMappings 行为一致）；放行语义沿用既有值
     * （methods GET/POST/PUT/DELETE/OPTIONS、headers 不限、预检缓存 1h、credentials 不开）。
     */
    @Bean
    public FilterRegistrationBean<CorsFilter> adminCorsFilter(CorsPolicyProvider corsPolicyProvider) {
        CorsConfigurationSource source = request -> {
            CorsConfiguration config = new CorsConfiguration();
            // per-request 整表快照：Nacos 推送后下一请求即新白名单（免重启热更）
            config.setAllowedOrigins(List.copyOf(corsPolicyProvider.allowedOrigins()));
            config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
            config.setAllowedHeaders(List.of("*"));
            config.setMaxAge(3600L);
            return config;
        };
        FilterRegistrationBean<CorsFilter> registration = new FilterRegistrationBean<>(new CorsFilter(source));
        registration.addUrlPatterns("/api/*");
        registration.setName("adminCorsFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);   // 先于签名/鉴权链应答预检
        return registration;
    }
}

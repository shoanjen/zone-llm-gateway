package com.zone.llmgateway.web.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnResource;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;

/**
 * 控制台静态托管（批 1 开源适配）：仅当 jar 内打包了 static/index.html（Maven profile `console`）时生效，
 * dev 运行（无静态资源）不注册任何 handler、行为零变化。
 * <p>自带 {@code /**} 资源链以先于 Boot 默认注册（hasMappingForPattern 守卫），使 Boot 默认
 * {@code /**} 不覆盖本配置；locations 同时保留 Boot 四个标准位置（doc.html 等 jar 内静态页不受损）。
 * 路由回退经 {@link SpaForwardResolver}；/assets/** 指纹文件长期缓存、其余 no-store（首页不缓存）。</p>
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnResource(resources = "classpath:/static/index.html")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SpaWebConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        if (!registry.hasMappingForPattern("/**")) {
            registry.addResourceHandler("/**")
                    .addResourceLocations("classpath:/static/", "classpath:/public/",
                            "classpath:/resources/", "classpath:/META-INF/resources/")
                    .setCacheControl(CacheControl.noStore())
                    .resourceChain(true)
                    .addResolver(new SpaForwardResolver.SpaResourceResolver());
        }
        // 前端构建产物带内容哈希，可长期缓存；其余（含 index.html）no-store 防旧壳
        registry.addResourceHandler("/assets/**")
                .addResourceLocations("classpath:/static/assets/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic());
    }
}

package com.zone.llmgateway.web.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletResponse;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 管理面接口文档装配（Knife4j/springdoc，仅 dev 生效——test/prod 由 yml 全禁）。
 * <p>spec admin-api-contract「管理面接口文档」：dev 分组可见 + basic 认证 + prod 禁用；
 * design D6：仅管理面 {@code /api/admin/v1/**} 进文档分组，数据面 {@code /v1/**}（OpenAI 兼容契约）不进。
 * <p>安全语义：全组标注 {@code Zone-Auth-Token}（会话）与 {@code Zone-Access-Token}（MD5 签名）双头；
 * 签名为逐请求升序拼串摘要，UI 在线调试需自备签名与 nonce——文档定位以契约查阅为主。
 */
@Configuration
public class OpenApiConfig {

    /** 会话头（suite ZoneTokenService 可吊销令牌，ttl=2h 单端互斥） */
    private static final String SESSION_HEADER = "Zone-Auth-Token";

    /** 签名头（api-sign-auth：stamp 升序拼串 + MD5 32 位小写） */
    private static final String SIGN_HEADER = "Zone-Access-Token";

    /**
     * OpenAPI 元信息与安全方案声明。
     *
     * @return 全局 OpenAPI 定义（管理面契约，含双请求头安全方案）
     */
    @Bean
    public OpenAPI adminOpenApi() {
        SecurityScheme sessionScheme = new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.HEADER).name(SESSION_HEADER)
                .description("登录态令牌：POST /auth/login 获取");
        SecurityScheme signScheme = new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.HEADER).name(SIGN_HEADER)
                .description("请求签名：参数+stamp(reqId/timestamp/platform) 升序拼串 &key=<secret> 后 MD5 32 位小写");
        return new OpenAPI().info(new Info().title("zone-llm-gateway 管理面 API")
                        .description("自研 LLM 网关管理面（动作式 POST 协议，ZoneResult 外壳）。"
                                + "鉴权链：签名 + requireLogin + nonce 防重放；GET 白名单仅 5 端点。"
                                + "在线调试需自备签名（nonce 一次性消费），建议以契约查阅为主。")
                        .version("v1"))
                .components(new Components().addSecuritySchemes(SESSION_HEADER, sessionScheme)
                        .addSecuritySchemes(SIGN_HEADER, signScheme))
                .addSecurityItem(new SecurityRequirement().addList(SESSION_HEADER).addList(SIGN_HEADER));
    }

    /**
     * 管理面文档分组（数据面 /v1 按 design D6 不进文档）。
     *
     * @param adminPrefix 管理面路径前缀（application.yml llm-gateway.admin.path-prefix，
     *                    实值 /api/admin/v1；GroupedOpenApi 不解析占位符，故注入后拼接）
     * @return 仅覆盖管理面路径的分组
     */
    @Bean
    public GroupedOpenApi adminGroup(@Value("${llm-gateway.admin.path-prefix:/api/admin/v1}") String adminPrefix) {
        return GroupedOpenApi.builder().group("管理面").pathsToMatch(adminPrefix + "/**").build();
    }

    /**
     * 文档禁用侧盾：springdoc 关闭（test/prod）时，knife4j UI 静态页（doc.html/swagger-ui，
     * 来自 jar 内 META-INF/resources，不受 api-docs 开关控制）一律 404——
     * 满足 spec admin-api-contract「404 或明确拒绝，不暴露任何接口元数据」；dev（enabled=true）不装配。
     */
    @Configuration
    @ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "false")
    static class DocShieldConfig {

        /**
         * 文档静态路径 404 盾（最高优先，先于资源映射）。
         *
         * @return 文档盾过滤器注册
         */
        @Bean
        public FilterRegistrationBean<Filter> docShieldFilter() {
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();
            registration.setFilter((request, response, chain) ->
                    ((HttpServletResponse) response).sendError(HttpServletResponse.SC_NOT_FOUND));
            registration.addUrlPatterns("/doc.html", "/swagger-ui/*", "/swagger-ui.html", "/webjars/*");
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
            registration.setName("docShieldFilter");
            return registration;
        }
    }
}

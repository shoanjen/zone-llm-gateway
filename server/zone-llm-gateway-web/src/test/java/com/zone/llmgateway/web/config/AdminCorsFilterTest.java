package com.zone.llmgateway.web.config;

import com.zone.llmgateway.domain.gateway.CorsPolicyProvider;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.CorsFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 管理面动态 CORS 过滤器场景单测（规格 config-center）：
 * 白名单内放行 / 白名单外拒绝(403 无 ACAO) / 预检应答 / 热更后新 origin 生效 / 仅注册 /api/*（数据面不经过滤器）。
 */
class AdminCorsFilterTest {

    private static final String DEFAULT_ORIGIN = "http://localhost:5209";

    private final List<String> origins = new ArrayList<>(List.of(
            "http://localhost:5209", "http://127.0.0.1:5209",
            "http://localhost:5210", "http://127.0.0.1:5210"));
    private final CorsPolicyProvider provider = () -> List.copyOf(origins);
    private final FilterRegistrationBean<CorsFilter> registration =
            new WebConfig(org.mockito.Mockito.mock(com.zone.llmgateway.service.service.ActorQueryService.class)).adminCorsFilter(provider);
    private final CorsFilter filter = registration.getFilter();

    private MockHttpServletResponse response;
    private MockFilterChain chain;

    @BeforeEach
    void setUp() {
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
    }

    private void doFilter(MockHttpServletRequest request) throws IOException, ServletException {
        filter.doFilter(request, response, chain);
    }

    private MockHttpServletRequest request(String method, String origin) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/admin/v1/apps/page");
        if (origin != null) {
            request.addHeader("Origin", origin);
        }
        return request;
    }

    @Test
    void registrationOnlyCoversAdminPaths() {
        assertTrue(registration.getUrlPatterns().contains("/api/*"));
        assertEquals(1, registration.getUrlPatterns().size());   // /v1 数据面不在注册面=无 CORS
    }

    @Test
    void whitelistedOriginPassesWithAcaoHeader() throws Exception {
        doFilter(request("POST", DEFAULT_ORIGIN));
        assertEquals(200, response.getStatus());
        assertEquals(DEFAULT_ORIGIN, response.getHeader("Access-Control-Allow-Origin"));
        assertTrue(chain.getRequest() != null, "非预检请求应继续过滤器链");
    }

    @Test
    void requestWithoutOriginContinuesWithoutCorsHeaders() throws Exception {
        doFilter(request("POST", null));
        assertNull(response.getHeader("Access-Control-Allow-Origin"));
        assertTrue(chain.getRequest() != null);
    }

    @Test
    void nonWhitelistedOriginRejectedWithoutAcao() throws Exception {
        doFilter(request("POST", "http://evil.example.com"));
        assertEquals(403, response.getStatus());
        assertNull(response.getHeader("Access-Control-Allow-Origin"));
        assertFalse(chain.getRequest() != null, "拒绝请求不得进入过滤器链");
    }

    @Test
    void preflightFromWhitelistedOriginAnsweredAndTerminated() throws Exception {
        MockHttpServletRequest preflight = request("OPTIONS", DEFAULT_ORIGIN);
        preflight.addHeader("Access-Control-Request-Method", "POST");
        preflight.addHeader("Access-Control-Request-Headers", "content-type,zone-auth-token");
        doFilter(preflight);
        assertEquals(200, response.getStatus());
        assertEquals(DEFAULT_ORIGIN, response.getHeader("Access-Control-Allow-Origin"));
        assertTrue(response.getHeader("Access-Control-Allow-Methods").contains("POST"));
        assertTrue(response.getHeader("Access-Control-Allow-Headers").contains("zone-auth-token"));
        assertEquals("3600", response.getHeader("Access-Control-Max-Age"));
        assertFalse(chain.getRequest() != null, "预检应答后终止，不进业务链");
    }

    @Test
    void preflightFromNonWhitelistedOriginRejected() throws Exception {
        MockHttpServletRequest preflight = request("OPTIONS", "http://evil.example.com");
        preflight.addHeader("Access-Control-Request-Method", "POST");
        doFilter(preflight);
        assertEquals(403, response.getStatus());
        assertNull(response.getHeader("Access-Control-Allow-Origin"));
    }

    @Test
    void hotUpdatedOriginPassesWithoutRestart() throws Exception {
        String newOrigin = "http://localhost:5211";
        assertFalse(origins.contains(newOrigin));
        origins.add(newOrigin);          // 模拟 Nacos 推送后的 provider 状态翻转（免重启）
        doFilter(request("POST", newOrigin));
        assertEquals(200, response.getStatus());
        assertEquals(newOrigin, response.getHeader("Access-Control-Allow-Origin"));
    }
}

package com.zone.llmgateway.web.config;

import org.springframework.core.io.Resource;
import org.springframework.web.servlet.resource.PathResourceResolver;

import java.io.IOException;
import java.util.Set;

/**
 * SPA 路由回退判定（批 1 控制台随 jar 托管）：
 * 命中控制台前端路由（无扩展名且不在保留前缀）而文件缺失时回退 index.html；
 * 接口面与资产类路径绝不回退——未匹配路径仍走既有 404 JSON 错误体。
 */
public final class SpaForwardResolver {

    /** 保留首段：后端接口与文档/资产面（与前端路由表、Controller 前缀对照定稿）。 */
    private static final Set<String> RESERVED_FIRST_SEGMENTS =
            Set.of("api", "v1", "actuator", "doc.html", "swagger-ui", "v3", "webjars");

    private SpaForwardResolver() {
    }

    /**
     * 判定请求路径是否为 SPA 路由回退候选。
     *
     * @param requestPath 请求路径（以 / 开头或空）
     * @return true=可回退 index.html；false=保留前缀/含扩展名/空路径
     */
    public static boolean isForwardCandidate(String requestPath) {
        if (requestPath == null || requestPath.isBlank()) {
            return false;
        }
        String path = requestPath;
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        if (path.isEmpty()) {
            return false;
        }
        int firstSlash = path.indexOf('/');
        String firstSegment = firstSlash >= 0 ? path.substring(0, firstSlash) : path;
        if (RESERVED_FIRST_SEGMENTS.contains(firstSegment)) {
            return false;
        }
        int lastSlash = path.lastIndexOf('/');
        String lastSegment = lastSlash >= 0 ? path.substring(lastSlash + 1) : path;
        return !lastSegment.contains(".");
    }

    /**
     * 资源解析器：文件存在则直出；缺失且为回退候选则返回 index.html；否则交还 404（NoResourceFound → BIZ-4004）。
     */
    static final class SpaResourceResolver extends PathResourceResolver {

        @Override
        protected Resource getResource(String resourcePath, Resource location) throws IOException {
            Resource requested = super.getResource(resourcePath, location);
            if (requested != null) {
                return requested;
            }
            if (isForwardCandidate("/" + resourcePath)) {
                return location.createRelative("index.html");
            }
            return null;
        }
    }
}

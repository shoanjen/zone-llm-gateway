package com.zone.llmgateway.infrastructure.identity;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

/**
 * 三家开放平台 REST 收口（research D1）：fastjson2 解析（禁 SDK=jackson）、
 * 服务端 token 进程内缓存（各家 TTL 不同，保守 60 分钟）、超时短平快。
 * WebClient 已在依赖面（上游适配器先例），此处复用。
 */
import java.util.Map;

public final class DirectoryRestClient {

    private DirectoryRestClient() {
    }

    /** GET JSON（附带 provider 语义的 token 头由调用方构造 URL/头）。 */
    public static JSONObject get(String url, Map<String, String> headers) {
        try {
            java.net.http.HttpRequest.Builder builder = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(url))
                    .timeout(java.time.Duration.ofSeconds(15))
                    .GET();
            headers.forEach(builder::header);
            java.net.http.HttpResponse<String> resp = client().send(builder.build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                throw new IllegalStateException("HTTP " + resp.statusCode() + ": " + excerpt(resp.body()));
            }
            return JSON.parseObject(resp.body());
        } catch (java.io.IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("身份源请求失败: " + e.getMessage(), e);
        }
    }

    /** POST JSON（钉钉 token 换取等）。 */
    public static JSONObject post(String url, String jsonBody) {
        try {
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(url))
                    .timeout(java.time.Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(jsonBody == null ? "" : jsonBody))
                    .build();
            java.net.http.HttpResponse<String> resp = client().send(request,
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                throw new IllegalStateException("HTTP " + resp.statusCode() + ": " + excerpt(resp.body()));
            }
            return JSON.parseObject(resp.body());
        } catch (java.io.IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("身份源请求失败: " + e.getMessage(), e);
        }
    }

    private static java.net.http.HttpClient client() {
        return Holder.CLIENT;
    }

    /** 懒加载单例（虚拟线程友好）。 */
    private static final class Holder {
        private static final java.net.http.HttpClient CLIENT = java.net.http.HttpClient.newHttpClient();
    }

    private static String excerpt(String body) {
        if (body == null) {
            return "";
        }
        return body.length() > 200 ? body.substring(0, 200) : body;
    }
}

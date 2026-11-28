package com.zone.llmgateway.infrastructure.gateway;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.domain.gateway.LlmUpstream;
import com.zone.llmgateway.domain.gateway.UpstreamException;
import com.zone.llmgateway.domain.service.UpstreamFrames;
import com.zone.llmgateway.domain.valueobject.UpstreamCall;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.domain.valueobject.UpstreamResult;
import com.zone.middleware.log.ZoneLog;
import io.netty.channel.ChannelOption;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;
import java.util.concurrent.TimeoutException;

/**
 * OpenAI 兼容 HTTP 适配基类：zhipu/deepseek/siliconflow/openai_compat 四家共用。
 * 端点 = base_url + /chat/completions；流式 bodyToFlux(String) 按行读取、不整包缓冲，
 * 透传与解析分离（透传保真，解析仅供计量）。
 */
public abstract class OpenAiCompatUpstream implements LlmUpstream {


    static String chatUrl(String baseUrl) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.endsWith("/chat/completions")) {
            return base;
        }
        return base + "/chat/completions";
    }

    private static boolean isTimeout(Throwable e) {
        Throwable t = e;
        while (t != null) {
            if (t instanceof TimeoutException) {
                return true;
            }
            String m = t.getMessage() == null ? "" : t.getMessage().toLowerCase();
            if (m.contains("timeout") || m.contains("did not observe any item")) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }

    @Override
    public UpstreamResult complete(UpstreamCall call) {
        long start = System.currentTimeMillis();
        try {
            String bodyStr = clientFor(call)
                    .post()
                    .uri(chatUrl(call.getBaseUrl()))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + call.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(call.getBody().toJSONString())
                    .retrieve()
                    .onStatus(status -> status.isError(), resp -> resp.bodyToMono(String.class)
                            .defaultIfEmpty("")
                            .flatMap(b -> Mono.error(UpstreamException.http(resp.statusCode().value(), b))))
                    .bodyToMono(String.class)
                    .timeout(Duration.ofMillis(call.getResponseTimeoutMs()))
                    .block();
            JSONObject json = JSON.parseObject(bodyStr);
            return UpstreamResult.builder()
                    .httpStatus(200)
                    .body(json)
                    .usage(json == null ? null : json.getJSONObject("usage"))
                    .costMs(System.currentTimeMillis() - start)
                    .build();
        } catch (UpstreamException e) {
            throw e;
        } catch (WebClientResponseException e) {
            throw UpstreamException.http(e.getStatusCode().value(), e.getResponseBodyAsString());
        } catch (RuntimeException e) {
            if (isTimeout(e)) {
                throw UpstreamException.timeout(e.getMessage());
            }
            if (e instanceof WebClientRequestException w) {
                throw UpstreamException.network(w.getMessage(), w);
            }
            ZoneLog.warn("OpenAiCompatUpstream", "complete", "上游调用异常 channel={} : {}", call.getChannelCode(), e.toString());
            throw UpstreamException.network(e.toString(), e);
        }
    }

    @Override
    public Flux<UpstreamFrame> stream(UpstreamCall call) {
        return clientFor(call)
                .post()
                .uri(chatUrl(call.getBaseUrl()))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + call.getApiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(call.getBody().toJSONString())
                .retrieve()
                .onStatus(status -> status.isError(), resp -> resp.bodyToMono(String.class)
                        .defaultIfEmpty("")
                        .flatMap(b -> Mono.error(UpstreamException.http(resp.statusCode().value(), b))))
                .bodyToFlux(String.class)
                // Spring 对 text/event-stream 会用 SSE reader 剥掉 "data:" 前缀；两种形态统一回填前缀后再解析
                .map(raw -> raw.startsWith("data:") || raw.startsWith(":") ? raw : "data: " + raw)
                // 相邻两帧间隔超时（含首帧到达）→ 流式超时可重试
                .timeout(Duration.ofMillis(Math.max(call.getStreamIdleTimeoutMs(), 1000)))
                .mapNotNull(UpstreamFrames::parse)
                .onErrorMap(TimeoutException.class, e -> UpstreamException.timeout("stream idle timeout"))
                .onErrorMap(WebClientResponseException.class,
                        e -> UpstreamException.http(e.getStatusCode().value(), e.getResponseBodyAsString()))
                .onErrorMap(WebClientRequestException.class,
                        e -> UpstreamException.network(e.getMessage(), e));
    }

    private WebClient clientFor(UpstreamCall call) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, Math.max(call.getConnectTimeoutMs(), 1000))
                .responseTimeout(Duration.ofMillis(Math.max(call.getResponseTimeoutMs(), 1000)));
        return WebClient.builder()
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }
}

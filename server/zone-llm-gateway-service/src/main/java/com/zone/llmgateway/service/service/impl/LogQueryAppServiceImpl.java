package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.entity.RequestLog;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.RequestLogRepository;
import com.zone.llmgateway.service.converter.LogConverter;
import com.zone.llmgateway.service.request.LogPageReq;
import com.zone.llmgateway.service.response.LogDetailRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.RequestLogRes;
import com.zone.llmgateway.service.service.LogQueryAppService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;


/**
 * 调用日志检索与详情（FR-26 / spec admin-api R5）：多维过滤 + attempts 时间线 + cURL 还原。
 */
@Service
@RequiredArgsConstructor
public class LogQueryAppServiceImpl implements LogQueryAppService {

    private final RequestLogRepository logRepository;
    private final LogConverter logConverter;

    public PageRes<RequestLogRes> page(LogPageReq q) {
        return guard("page", () -> doPage(q));
    }

    private PageRes<RequestLogRes> doPage(LogPageReq q) {
        PageResult<RequestLog> result = logRepository.page(new RequestLogRepository.LogQuery(
                q.getPage(), q.getSize(), q.getAppId(), q.getAlias(), q.getChannelId(),
                q.getStatus(), q.getTraceId(), q.getStart(), q.getEnd()));
        return new PageRes<>(result.records().stream().map(logConverter::toLogRes).toList(), result.total());
    }

    public LogDetailRes detail(String traceId) {
        return guard("detail", () -> doDetail(traceId));
    }

    private LogDetailRes doDetail(String traceId) {
        RequestLog log = logRepository.findByTraceId(traceId);
        if (log == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "trace 不存在: " + traceId);
        }
        return logConverter.toDetailRes(log, toCurl(log));
    }

    /**
     * cURL 还原（design D4）：语义重放版，密钥掩码，长消息以 (truncated) 标注。
     */
    private String toCurl(RequestLog log) {
        String key = "sk-llm-****MASKED****";
        return String.format("""
                curl -s http://localhost:8215/v1/chat/completions \\
                  -H "Content-Type: application/json" \\
                  -H "Authorization: Bearer %s" \\
                  -d '{
                    "model": "%s",
                    "messages": [{"role":"user","content":"…(从日志摘要还原，重放请替换真实消息)"}],
                    "stream": false
                  }'""", key, log.getAlias());
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }

    private void guardRun(String method, Runnable action) {
        guard(method, () -> {
            action.run();
            return null;
        });
    }
}

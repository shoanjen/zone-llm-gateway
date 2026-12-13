package com.zone.llmgateway.web.advice;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.common.trace.TraceIds;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.log.ZoneLog;
import com.zone.middleware.log.ZoneTraceContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 数据面统一错误体（spec data-plane R5）：OpenAI 风格 {"error":{message,type,code,trace_id}}。
 * 优先级高于二方包全局异常处理器（zone-middleware-web advice @Order 最低，本项目数据面 advice 覆盖之，
 * 保证 /v1/** 错误体不被 ZoneResult 包装——spec admin-api-contract「契约面隔离」）。
 * 错误体一律预设 JSON Content-Type：Spring 见已预设的具体类型即跳过 Accept 协商，
 * 流式请求带 Accept: text/event-stream 时错误体才不会被协商失败吞成 500（与 OpenAI 官方行为一致）。
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.zone.llmgateway.web.controller.dataplane")
public class DataPlaneExceptionHandler {

    private static final MediaType ERROR_MEDIA_TYPE = MediaType.APPLICATION_JSON;

    @ExceptionHandler(GatewayException.class)
    public ResponseEntity<JSONObject> handleGateway(GatewayException e) {
        String traceId = e.getTraceId() != null ? e.getTraceId() : ZoneTraceContext.getTraceId();
        return ResponseEntity.status(e.getErrorCode().httpStatus())
                .contentType(ERROR_MEDIA_TYPE)
                .body(errorBody(e, traceId));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<JSONObject> handleUnknown(Exception e) {
        ZoneLog.error("DataPlaneExceptionHandler", "handleUnknown", "数据面未预期异常", e);
        String traceId = ZoneTraceContext.getTraceId() != null ? ZoneTraceContext.getTraceId()
                : TraceIds.next();
        return ResponseEntity.status(500)
                .contentType(ERROR_MEDIA_TYPE)
                .body(errorBody(
                        new GatewayException(GatewayErrorCode.INTERNAL_ERROR,
                                "internal gateway error"), traceId));
    }

    private JSONObject errorBody(GatewayException e, String traceId) {
        return new JSONObject().fluentPut("error", new JSONObject()
                .fluentPut("message", e.getMessage())
                .fluentPut("type", e.getErrorCode().type())
                .fluentPut("code", e.getErrorCode().code())
                .fluentPut("trace_id", traceId));
    }
}

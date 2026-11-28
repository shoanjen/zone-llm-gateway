package com.zone.llmgateway.web.advice;

import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.result.ZoneResult;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 框架路由异常翻译（规范三：业务失败交统一异常体系，不让路由类异常落 SYS-9999 兜底）：
 * 未映射路径（含旧前缀 /api/admin 残留请求）→ 404 + BIZ-4004；HTTP 方法不匹配 → 405 + BIZ-4001。
 * Order 高于二方包兜底 advice（LOWEST）、低于数据面协议 advice（HIGHEST）。
 */
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
@RestControllerAdvice
public class FrameworkExceptionAdvice {

    /** 404：接口不存在（旧前缀/拼错路径），语义化返回而非 SYS-9999 掩蔽 */
    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public ResponseEntity<ZoneResult<Void>> handleNoHandler(Exception e) {
        return ResponseEntity.status(404)
                .body(ZoneResult.fail(BusinessError.DATA_NOT_FOUND, "接口不存在"));
    }

    /** 405：HTTP 方法与端点不符（如 POST 打到 GET 白名单端点） */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ZoneResult<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        return ResponseEntity.status(405)
                .body(ZoneResult.fail(BusinessError.PARAM_INVALID, "HTTP 方法不支持: " + e.getMethod()));
    }
}

package com.zone.llmgateway.web.audit;

import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.manager.AuditContext;
import com.zone.llmgateway.service.request.AuditRecordCmd;
import com.zone.llmgateway.service.service.AuditAppService;
import com.zone.middleware.common.util.JsonUtil;
import com.zone.middleware.common.util.ZoneIpUtils;
import com.zone.middleware.log.ZoneLog;
import com.zone.middleware.security.context.ZoneSecurityContext;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.regex.Pattern;

/**
 * 审计切面（spec usage-governance R8）：记录操作者/动作/资源/返回快照/IP/时间。
 * before 快照由应用服务在变更前以 AuditContext.holdBefore() 暂存，切面合并后经
 * 应用服务 AuditAppService 落库（适配层不直触仓储）。
 * 快照 JSON 中 apiKey/plaintext 字段一律脱敏（厂商/签发明文永不入审计）。
 * resourceId 取返回外壳 data 的 id 字段；统一返回体为二方包 ZoneResult（2026-11-28 对齐批次退役旧 Result shim）。
 */
@Aspect
@Component
@RequiredArgsConstructor
public class AdminAuditAspect {

    /**
     * 快照 JSON 中 apiKey/plaintext 字段值脱敏（含请求 DTO 兜底——即便未来记录入参也不泄密）
     */
    private static final Pattern SENSITIVE_FIELD =
            Pattern.compile("(\"(?:apiKey|plaintext)\"\\s*:\\s*\")[^\"]*(\")");

    private final AuditAppService auditAppService;
    private final AuditContext auditContext;

    static String maskApiKey(String json) {
        return json == null ? null : SENSITIVE_FIELD.matcher(json).replaceAll("$1***$2");
    }

    @Around("@annotation(audited)")
    public Object around(ProceedingJoinPoint pjp, Audited audited) throws Throwable {
        Object result = pjp.proceed();
        try {
            String before = maskApiKey(auditContext.pollBefore());
            String after = maskApiKey(extractJson(result));
            String resourceId = extractResourceId(result, audited.resourceIdField());
            auditAppService.record(new AuditRecordCmd(currentUid(), currentUsername(),
                    audited.action(), audited.resourceType(), resourceId, before, after, currentIp()));
        } catch (Exception e) {
            // 审计失败不影响业务结果，但必须留痕排查
            ZoneLog.warn("AdminAuditAspect", "around", "审计落库失败 action={}: {}", e, audited.action(), e.getMessage());
        }
        return result;
    }

    /**
     * 返回体外壳 data：统一 ZoneResult（旧 Result shim 已退役）。
     */
    private Object dataOf(Object result) {
        if (result instanceof com.zone.middleware.common.result.ZoneResult<?> zr) {
            return zr.getData();
        }
        return null;
    }

    private String extractJson(Object result) {
        Object data = dataOf(result);
        return data == null ? null : JsonUtil.toJson(data);
    }

    private String extractResourceId(Object result, String field) {
        Object data = dataOf(result);
        if (data == null) {
            return null;
        }
        if (data instanceof java.util.Map<?, ?> map) {
            Object id = map.get(field);
            return id == null ? null : String.valueOf(id);
        }
        try {
            var obj = JsonUtil.fromJson(JsonUtil.toJson(data), com.alibaba.fastjson2.JSONObject.class);
            Object id = obj == null ? null : obj.get(field);
            return id == null ? null : String.valueOf(id);
        } catch (Exception ignore) {
            return null;
        }
    }

    private Long currentUid() {
        AdminSession session = ZoneSecurityContext.currentUser(AdminSession.class);
        if (session == null || session.userId() == null) {
            return null;
        }
        try {
            return Long.parseLong(session.userId());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String currentUsername() {
        AdminSession session = ZoneSecurityContext.currentUser(AdminSession.class);
        return session == null || session.username() == null ? "system" : session.username();
    }

    private String currentIp() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs == null ? null : ZoneIpUtils.getClientIp(attrs.getRequest());
    }
}

package com.zone.llmgateway.web.audit;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.gateway.AuditSink;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.domain.valueobject.AuditEntry;
import com.zone.llmgateway.common.audit.AuditMasker;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.common.util.JsonUtil;
import com.zone.middleware.log.ZoneTraceContext;
import com.zone.middleware.common.util.ZoneIpUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Arrays;
import java.util.List;

/**
 * 管理操作审计切面（批 4 T008）：环绕 @Audited——
 * <ul>
 *   <li>成功：args 掩码+截断作 summary，返回 {@code ZoneResult.data} 提 {@code resourceIdField} 作 resource_id，OK；</li>
 *   <li>异常：result=FAIL + 失败码（ZoneBusinessException 取 BIZ 码，其他取异常类名），<b>原样重抛不吞</b>；</li>
 *   <li>actor 取 ActorContextHolder（未拦截路径=SYSTEM：memberId null / name system）；ip/trace/req 全要素；</li>
 *   <li>投递经 AuditSink（有界队列微批），审计故障不阻断业务。</li>
 * </ul>
 * 注意：CGLIB 代理对 final 方法不拦截——@Audited 目标方法不得为 final（boot 装配核对项）。
 */
@Aspect
@Component
public class AuditAspect {

    private final AuditSink auditSink;
    private final GatewayProperties props;

    public AuditAspect(AuditSink auditSink, GatewayProperties props) {
        this.auditSink = auditSink;
        this.props = props;
    }

    /**
     * 环绕 @Audited 方法：结果/异常双录，异常原样重抛。
     */
    @Around("@annotation(audited)")
    public Object around(ProceedingJoinPoint pjp, Audited audited) throws Throwable {
        Object result = null;
        Throwable failure = null;
        try {
            result = pjp.proceed();
            return result;
        } catch (Throwable t) {
            failure = t;
            throw t;
        } finally {
            emit(pjp, audited, result, failure);
        }
    }

    /** 组装并投递审计条目（fail-open：组装异常静默——审计不得影响业务响应）。 */
    private void emit(ProceedingJoinPoint pjp, Audited audited, Object result, Throwable failure) {
        try {
            ActorContext actor = ActorContextHolder.current();
            boolean ok = failure == null;
            String code = null;
            if (!ok) {
                code = failure instanceof ZoneBusinessException zbe
                        ? zbe.getError().getCode()
                        : failure.getClass().getSimpleName();
            }
            Object[] args = pjp.getArgs();
            String summary = summarize(filterSerializableArgs(args));
            auditSink.record(new AuditEntry(
                    actor == null ? null : actor.memberId(),
                    actor == null ? "system" : actor.username(),
                    actor == null ? AuditEntry.KIND_SYSTEM : AuditEntry.KIND_MEMBER,
                    audited.action(),
                    audited.resourceType(),
                    ok ? extractResourceId(result, audited.resourceIdField()) : null,
                    summary,
                    ok ? AuditEntry.RESULT_OK : AuditEntry.RESULT_FAIL,
                    code,
                    clientIp(),
                    ZoneTraceContext.getTraceId(),
                    ZoneTraceContext.getReqId()));
        } catch (Exception e) {
            // 审计组装失败不改变业务结果（fail-open）
        }
    }

    /** 过滤不可序列化参数（Servlet/静态持有类型），只保留业务 Req。 */
    private Object[] filterSerializableArgs(Object[] args) {
        if (args == null) {
            return new Object[0];
        }
        return Arrays.stream(args)
                .filter(a -> !(a instanceof HttpServletRequest)
                        && !(a instanceof org.springframework.core.io.Resource))
                .toArray();
    }

    /** args → JSON → 双层掩码 + 截断（失败降级为参数类名列表）。 */
    private String summarize(Object[] args) {
        String json;
        try {
            json = JsonUtil.toJson(args.length == 1 ? args[0] : args);
        } catch (Exception e) {
            json = "[\"" + Arrays.stream(args).map(a -> a == null ? "null" : a.getClass().getSimpleName())
                    .reduce((a, b) -> a + "\",\"" + b).orElse("") + "\"]";
        }
        return AuditMasker.mask(json, props.getAudit().getSummaryMaxChars());
    }

    /** 成功结果提 resource_id：ZoneResult.data 按字段名（record 组件或 POJO 属性，fastjson2 反射）。 */
    private String extractResourceId(Object result, String field) {
        if (result == null || field == null || field.isBlank()) {
            return null;
        }
        try {
            JSONObject json = (JSONObject) JSONObject.from(result);
            Object data = json == null ? null : json.get("data");
            if (data == null) {
                return null;
            }
            JSONObject dataJson = (JSONObject) JSONObject.from(data);
            Object v = dataJson == null ? null : dataJson.get(field);
            return v == null ? null : String.valueOf(v);
        } catch (Exception e) {
            return null;
        }
    }

    /** 当前请求 IP；非 Web 线程返回 null（内部行为）。 */
    private String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            return ZoneIpUtils.getClientIp(request);
        }
        return null;
    }
}

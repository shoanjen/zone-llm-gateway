package com.zone.llmgateway.service.manager;

import com.zone.middleware.common.util.JsonUtil;
import org.springframework.stereotype.Service;

/**
 * before 快照暂存（ThreadLocal，应用服务在变更前调用 holdBefore）；
 * web 审计切面在方法返回后取走并落库。
 */
@Service
public class AuditContext {

    private final ThreadLocal<String> beforeHolder = new ThreadLocal<>();

    public void holdBefore(Object entity) {
        beforeHolder.set(entity == null ? null : JsonUtil.toJson(entity));
    }

    public String pollBefore() {
        try {
            return beforeHolder.get();
        } finally {
            beforeHolder.remove();
        }
    }
}

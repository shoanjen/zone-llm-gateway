package com.zone.llmgateway.web.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 管理面写操作审计标记（FR-12）。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audited {

    /**
     * 动作名，如 create_app / disable_key / update_route
     */
    String action();

    /**
     * 资源类型，如 app / api_key / channel / model / route
     */
    String resourceType();

    /**
     * 由被注解方法在返回值中以 JSON 提供；切面统一取返回 Result.data
     */
    String resourceIdField() default "id";
}

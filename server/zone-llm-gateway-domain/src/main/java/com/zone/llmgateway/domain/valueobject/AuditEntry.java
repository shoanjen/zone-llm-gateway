package com.zone.llmgateway.domain.valueobject;

/**
 * 审计条目（批 4，data-model §1）：写入侧不可变全要素载荷。
 * created_at 由库时间生成（DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3)，时钟回拨免疫），不随载荷传递。
 *
 * @param actorMemberId  真实操作成员 id；SYSTEM 行为 null
 * @param actorName      成员名/账号；系统记作业名（如 system:startup-seed）
 * @param actorKind      MEMBER / SYSTEM
 * @param action         动作名（@Audited action 命名域，或认证事件动作 login_fail 等）
 * @param resourceType   app/api_key/channel/…/auth
 * @param resourceId     字符串复合定位（如 app:2）；可空
 * @param summary        掩码+截断后的载荷 JSON（写入前经 AuditMasker 单点处理）
 * @param result         OK / FAIL
 * @param code           失败码（BIZ-xxx 或数据面码）；成功为 null
 * @param clientIp       ZoneIpUtils.getClientIp()；内部行为 null
 * @param traceId        ZoneTraceContext 双标识（平台 access 行互查锚）
 * @param reqId          请求标识
 */
public record AuditEntry(
        Long actorMemberId,
        String actorName,
        String actorKind,
        String action,
        String resourceType,
        String resourceId,
        String summary,
        String result,
        String code,
        String clientIp,
        String traceId,
        String reqId) {

    public static final String RESULT_OK = "OK";
    public static final String RESULT_FAIL = "FAIL";
    public static final String KIND_MEMBER = "MEMBER";
    public static final String KIND_SYSTEM = "SYSTEM";
}

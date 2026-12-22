package com.zone.llmgateway.domain.valueobject;

/**
 * 限流/并发主体（批 3a D4）：应用级或密钥级。
 * 纯领域值对象（框架无关）；Redis 键面与 JVM 槽位经 {@link #token()} 统一寻址——
 * 应用级保持旧键面（升级不丢分钟窗口），密钥级走 k: 新维度，同 id 两主体互不串扰。
 *
 * @param kind 主体类型（app/key）
 * @param id   主体 id
 */
public record LimitSubject(String kind, long id) {

    public static final String KIND_APP = "app";
    public static final String KIND_KEY = "key";

    /**
     * 应用级主体（旧键面兼容）。
     *
     * @param appId 应用 id
     * @return 主体
     */
    public static LimitSubject app(long appId) {
        return new LimitSubject(KIND_APP, appId);
    }

    /**
     * 密钥级主体（k: 新维度）。
     *
     * @param keyId 密钥 id
     * @return 主体
     */
    public static LimitSubject key(long keyId) {
        return new LimitSubject(KIND_KEY, keyId);
    }

    /**
     * 是否应用级主体。
     *
     * @return true=应用级
     */
    public boolean isApp() {
        return KIND_APP.equals(kind);
    }

    /**
     * 寻址令牌：应用级=裸 id（键面与历史一致），密钥级=k: 前缀。
     *
     * @return 键面令牌
     */
    public String token() {
        return isApp() ? String.valueOf(id) : KIND_KEY.charAt(0) + ":" + id;
    }
}

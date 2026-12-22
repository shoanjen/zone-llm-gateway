package com.zone.llmgateway.domain.valueobject;

import com.zone.llmgateway.domain.entity.App;
import lombok.Builder;
import lombok.Value;

/**
 * 数据面管道执行上下文（不可变值对象）：认证产出、管道与计量共读。
 * 管道解析态（请求摘要/路由来源）随 PipelineCall 承载，不在此处。
 */
@Value
@Builder
public class PipelineContext {

    String traceId;
    App app;
    /** 内部调用（Playground）为空 */
    Long apiKeyId;
    /** API Key 绑定的路由覆盖（NULL=跟随应用默认），认证时带入 */
    Long apiKeyRouteId;
    /** 批 3a 归因：事件时刻密钥归属成员快照（认证时从密钥实体带入；内部调用为空） */
    Long ownerMemberId;
    /** 批 3a D4：密钥显示名（限额错误信息点名） */
    String keyName;
    /** 密钥级每分钟上限（null/0=不设限） */
    Integer keyQpmLimit;
    /** 密钥级并发上限（null/0=不设限） */
    Integer keyConcurrencyLimit;
    /** 密钥级每日 token 上限（null/0=不设限） */
    Long keyDailyTokenQuota;
    String clientIp;
    /** 对外模型别名 */
    String alias;
    /** 请求 URI（如 /v1/chat/completions），落平台 access 行 path 列；Playground 为固定值 */
    String path;
    long startTimeMs;

    public long elapsedMs() {
        return System.currentTimeMillis() - startTimeMs;
    }
}

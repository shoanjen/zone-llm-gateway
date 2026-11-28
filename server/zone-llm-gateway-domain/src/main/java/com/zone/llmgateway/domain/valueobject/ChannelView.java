package com.zone.llmgateway.domain.valueobject;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.domain.entity.Channel;

/**
 * 渠道领域视图：渠道实体 + 凭据解引用结果与生效状态（由基础设施构建）。
 * effectiveStatus：1 启用 0 禁用 2 待配置（未知厂商/适配器未注册/凭据缺失视同待配置）。
 */
public record ChannelView(Channel channel, String apiKey, int effectiveStatus, JSONObject mockConfig) {

    public static final int STATUS_ENABLED = 1;
    public static final int STATUS_DISABLED = 0;
    public static final int STATUS_UNCONFIGURED = 2;
}

package com.zone.llmgateway.domain.valueobject;

import com.alibaba.fastjson2.JSONObject;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 流式帧：payload 为上游 "data:" 行的原始负载（透传保真），
 * usage/finishReason 为旁路解析结果（允许为 null，解析失败不影响透传）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpstreamFrame {

    public static final String DONE_PAYLOAD = "[DONE]";

    /**
     * data: 行负载原文
     */
    private String payload;
    /**
     * 是否为 [DONE] 终止帧
     */
    private boolean done;
    /**
     * 旁路解析出的 usage（可能为 null）
     */
    private JSONObject usage;
    /**
     * choices[0].finish_reason（可能为 null）
     */
    private String finishReason;
}

package com.zone.llmgateway.service.request;

import com.alibaba.fastjson2.JSONArray;
import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * Playground 对话请求（治理/路由/容灾/计量语义与数据面一致）。
 * 字段与页面滑杆一一对应；top_p/max_tokens 经 SmartMatch 读取后以 OpenAI 键名回填上游请求体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PlaygroundChatReq extends BaseRequest {

    @NotBlank(message = "model 必填")
    private String model;
    private JSONArray messages;
    private Boolean stream;
    private Double temperature;
    private Double topP;
    private Integer maxTokens;

    /**
     * 转数据面管线请求体（OpenAI 键名透传，与旧 JSONObject 契约一致）。
     */
    public com.alibaba.fastjson2.JSONObject toBody() {
        com.alibaba.fastjson2.JSONObject body = new com.alibaba.fastjson2.JSONObject();
        body.put("model", model);
        if (messages != null) body.put("messages", messages);
        if (stream != null) body.put("stream", stream);
        if (temperature != null) body.put("temperature", temperature);
        if (topP != null) body.put("top_p", topP);
        if (maxTokens != null) body.put("max_tokens", maxTokens);
        return body;
    }
}

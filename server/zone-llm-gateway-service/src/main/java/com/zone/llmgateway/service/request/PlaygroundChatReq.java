package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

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
@Schema(description = "Playground 对话请求（治理/路由/容灾/计量与数据面一致）")
public class PlaygroundChatReq extends BaseRequest {

    @NotBlank(message = "model 必填")
    @Schema(description = "模型别名")
    private String model;
    @Schema(description = "对话消息数组（OpenAI messages 形态）")
    private JSONArray messages;
    @Schema(description = "是否流式（缺省 false）")
    private Boolean stream;
    @Schema(description = "采样温度")
    private Double temperature;
    @Schema(description = "核采样 top_p")
    private Double topP;
    @Schema(description = "最大生成 tokens")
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

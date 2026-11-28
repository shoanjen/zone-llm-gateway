package com.zone.llmgateway.domain.valueobject;

import com.alibaba.fastjson2.JSONObject;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 非流式上游响应结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpstreamResult {

    private int httpStatus;
    /**
     * 上游响应体 JSON（原样返回给下游，必要时补 usage）
     */
    private JSONObject body;
    /**
     * usage 对象（可能为 null）
     */
    private JSONObject usage;
    /**
     * 上游耗时 ms
     */
    private long costMs;
}

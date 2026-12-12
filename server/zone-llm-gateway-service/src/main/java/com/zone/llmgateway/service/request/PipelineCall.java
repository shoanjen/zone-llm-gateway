package com.zone.llmgateway.service.request;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.domain.valueobject.PipelineContext;

/**
 * 管道调用命令（入参对象化：调用上下文 + OpenAI 兼容报文负载，规范「方法入参 >= 2 抽对象」）。
 * summary/routeSource 为管道运行期解析态（解析后写入，计量落库读取），故为可变载体。
 */
public final class PipelineCall {

    private final PipelineContext ctx;
    private final JSONObject body;
    private String summary;
    private String routeSource;
    /** 调用模式：stream（流式）/ sync（非流式），由调用入口在发起前显式设定，计量不再按 TTFT 推断 */
    private String callMode = "sync";

    public PipelineCall(PipelineContext ctx, JSONObject body) {
        this.ctx = ctx;
        this.body = body;
    }

    public PipelineContext ctx() {
        return ctx;
    }

    public JSONObject body() {
        return body;
    }

    public String getCallMode() {
        return callMode;
    }

    public void setCallMode(String callMode) {
        this.callMode = callMode;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getRouteSource() {
        return routeSource;
    }

    public void setRouteSource(String routeSource) {
        this.routeSource = routeSource;
    }
}

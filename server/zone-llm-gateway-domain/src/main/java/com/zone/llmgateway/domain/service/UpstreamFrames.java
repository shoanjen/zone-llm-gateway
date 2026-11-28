package com.zone.llmgateway.domain.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;

/**
 * SSE 行解析（透传与解析分离）：payload 保真，usage/finish_reason 旁路提取，解析失败不影响透传。
 */
public final class UpstreamFrames {

    private UpstreamFrames() {
    }

    /**
     * 解析一行 SSE 输入；非 data 行（空行/注释）返回 null。
     */
    public static UpstreamFrame parse(String line) {
        if (line == null) {
            return null;
        }
        String t = line.trim();
        if (t.isEmpty() || t.startsWith(":")) {
            return null;
        }
        if (!t.startsWith("data:")) {
            return null;
        }
        String payload = t.substring(5).trim();
        if (payload.isEmpty()) {
            return null;
        }
        boolean done = UpstreamFrame.DONE_PAYLOAD.equals(payload);
        JSONObject usage = null;
        String finishReason = null;
        if (!done) {
            try {
                JSONObject json = JSON.parseObject(payload);
                usage = json.getJSONObject("usage");
                com.alibaba.fastjson2.JSONArray choices = json.getJSONArray("choices");
                if (choices != null && !choices.isEmpty()) {
                    JSONObject c0 = choices.getJSONObject(0);
                    if (c0 != null) {
                        finishReason = c0.getString("finish_reason");
                    }
                }
            } catch (Exception ignore) {
                // 旁路解析失败不影响透传（透传保真原则）
            }
        }
        return new UpstreamFrame(payload, done, usage, finishReason);
    }
}

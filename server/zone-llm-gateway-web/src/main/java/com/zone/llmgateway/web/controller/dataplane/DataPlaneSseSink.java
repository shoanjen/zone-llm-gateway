package com.zone.llmgateway.web.controller.dataplane;

import com.zone.llmgateway.service.service.DataPlaneStreamSink;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

import java.io.PrintWriter;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 数据面流式交付的 PrintWriter 适配：OpenAI 字节契约在此写出
 * （data: {payload}\n\n 行格式）；断连检测经 writer.checkError 回传应用层。
 */
final class DataPlaneSseSink implements DataPlaneStreamSink {

    private final HttpServletResponse response;
    private final PrintWriter writer;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    DataPlaneSseSink(HttpServletResponse response, PrintWriter writer) {
        this.response = response;
        this.writer = writer;
    }

    @Override
    public void onReady(String traceId) {
        response.setHeader("X-Gw-Trace-Id", traceId);
    }

    @Override
    public boolean onFrame(String payload) {
        if (closed.get()) {
            return true; // 已关闭：静默丢弃帧，等待服务侧结束
        }
        writer.write("data: " + payload + "\n\n");
        writer.flush();
        return !writer.checkError();
    }

    @Override
    public void onError(String errorJson) {
        if (closed.get()) {
            return;
        }
        try {
            writer.write("data: " + errorJson + "\n\n");
            writer.flush();
        } catch (Exception ignore) {
            // 客户端已断
        }
    }

    @Override
    public boolean isBroken() {
        return writer.checkError();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            try {
                writer.close();
            } catch (Exception ignore) {
                // 关闭失败不影响终止语义
            }
        }
    }
}

package com.zone.llmgateway.web.controller.dataplane;

import com.zone.llmgateway.service.service.DataPlaneStreamSink;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 数据面流式交付的 PrintWriter 适配：OpenAI 字节契约在此写出
 * （data: {payload}\n\n 行格式）；断连检测经 writer.checkError 回传应用层。
 * 响应头在 open 时才提交：首帧前失败（认证/治理/容灾穷尽）由异常处理器写出真实状态码与错误体。
 */
final class DataPlaneSseSink implements DataPlaneStreamSink {

    private final HttpServletResponse response;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    /** open 后才有值；此前写出请求一律拒绝 */
    private volatile PrintWriter writer;

    DataPlaneSseSink(HttpServletResponse response) {
        this.response = response;
    }

    @Override
    public void open(String traceId) {
        response.setStatus(200);
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("X-Gw-Trace-Id", traceId);
        try {
            PrintWriter w = response.getWriter();
            w.flush(); // 提交响应头
            writer = w;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Override
    public boolean onFrame(String payload) {
        if (closed.get()) {
            return true; // 已关闭：静默丢弃帧，等待服务侧结束
        }
        PrintWriter w = writer;
        if (w == null) {
            return false; // 未 open：拒绝写出
        }
        w.write("data: " + payload + "\n\n");
        w.flush();
        return !w.checkError();
    }

    @Override
    public void onError(String errorJson) {
        if (closed.get() || writer == null) {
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
        return writer != null && writer.checkError();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            try {
                if (writer != null) {
                    writer.close();
                }
            } catch (Exception ignore) {
                // 关闭失败不影响终止语义
            }
        }
    }
}

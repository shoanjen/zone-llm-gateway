package com.zone.llmgateway.domain.gateway;

import com.zone.llmgateway.domain.valueobject.UpstreamCall;
import com.zone.llmgateway.domain.valueobject.UpstreamFrame;
import com.zone.llmgateway.domain.valueobject.UpstreamResult;
import reactor.core.publisher.Flux;

/**
 * 上游适配 SPI：一个 provider 一个实现；新增 OpenAI 兼容厂商 = 新增 1 个子类 + 渠道登记，零路由代码改动（NFR-06）。
 * 适配层不接触数据库/路由/限流——由 core 解析好调用参数后传入。
 */
public interface LlmUpstream {

    /**
     * provider 标识：zhipu/deepseek/siliconflow/openai_compat/mock
     *
     * @return provider 标识
     */
    String provider();

    /**
     * 非流式调用；失败抛 UpstreamException（含错误分类）。
     *
     * @param call 上游调用参数
     * @return 上游完整结果
     * @throws com.zone.llmgateway.domain.gateway.UpstreamException 上游调用失败（含错误分类）
     */
    UpstreamResult complete(UpstreamCall call);

    /**
     * 流式调用：返回逐帧 Flux（透传保真，旁路解析）；失败抛 UpstreamException 或在 Flux 中发射错误。
     *
     * @param call 上游调用参数
     * @return 逐帧 Flux
     * @throws com.zone.llmgateway.domain.gateway.UpstreamException 同步阶段失败抛出（异步失败经 Flux 发射错误）
     */
    Flux<UpstreamFrame> stream(UpstreamCall call);
}

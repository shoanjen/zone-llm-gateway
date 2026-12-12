package com.zone.llmgateway.service.request;

import com.zone.llmgateway.domain.valueobject.PipelineContext;

/**
 * 数据面失败行记录命令（入参对象化）：请求在进入计量前就失败的出口（认证失败 / 治理拒绝 /
 * 模型不存在 / 容灾穷尽 / 上游拒绝），带上失败访问行所需的全部来源信息。
 *
 * @param ctx            管道上下文（取应用、密钥、traceId）；认证失败时尚无应用，为 null
 * @param path           请求 URI（落访问行 path）
 * @param clientIp       客户端 IP
 * @param requestedModel 调用方请求的模型别名，可为 null（请求体没有 model）
 * @param failure        导致请求失败的异常
 * @param stream         是否流式请求
 * @param summary        请求摘要，可空
 * @param latencyMs      请求耗时（毫秒）
 */
public record DataPlaneFailureCmd(PipelineContext ctx, String path, String clientIp, String requestedModel,
                                  RuntimeException failure, boolean stream, String summary, long latencyMs) {
}

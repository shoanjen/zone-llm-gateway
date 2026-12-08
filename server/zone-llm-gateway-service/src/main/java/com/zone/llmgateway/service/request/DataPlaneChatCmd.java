package com.zone.llmgateway.service.request;

/** 数据面 chat 命令（入参对象化）：Bearer 凭据原文 + 客户端 IP + 请求 URI（落 access 行 path 列）；模型别名由 body 顶层 model 承载。 */
public record DataPlaneChatCmd(String bearerToken, String clientIp, String path) {
}

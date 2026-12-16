package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 控制台运行时配置契约（字段名=前端 JSON 契约）：控制台启动时拉取一次。
 */
@Schema(description = "控制台运行时配置")
public record ConsoleConfigRes(
        @Schema(description = "管理面接口签名密钥（与构建期 VITE_ZONE_SIGN_SECRET 同值下发；空 = 未配置") String signSecret,
        @Schema(description = "日志平台检索台地址（空 = 控制台不显示失败请求检索卡片）") String logPlatformUrl) {
}

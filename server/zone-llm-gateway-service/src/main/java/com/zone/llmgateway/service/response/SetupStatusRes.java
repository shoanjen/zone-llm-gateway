package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 初始化状态（前端首屏判定是否进向导）。
 */
@Schema(description = "初始化状态")
public record SetupStatusRes(
            @Schema(description = "是否已初始化（成员表非空）") boolean initialized,
            @Schema(description = "已启用的外部身份源类型") List<String> identitySourcesEnabled) {
}

package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;

/**
 * 接入代码片段查询（GET 查询串 POJO 绑定；appId 由路径变量在接入层回填）。
 */
@Data
@Schema(description = "接入代码片段查询（GET 查询串绑定）")
public class CodeSamplesQuery {

    @Schema(description = "应用 id（路径变量回填）")
    private Long appId;

    @Schema(description = "密钥 id（可选）")
    private String keyId;
}

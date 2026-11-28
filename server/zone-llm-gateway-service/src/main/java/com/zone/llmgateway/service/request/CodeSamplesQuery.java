package com.zone.llmgateway.service.request;

import lombok.Data;

/**
 * 接入代码片段查询（GET 查询串 POJO 绑定；appId 由路径变量在接入层回填）。
 */
@Data
public class CodeSamplesQuery {

    private Long appId;

    private String keyId;
}

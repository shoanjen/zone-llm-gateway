package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.CodeSamplesQuery;
import com.zone.llmgateway.service.response.CodeSamplesRes;

/**
 * CodeGenService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface CodeGenService {

    /**
     * 生成接入代码：curl/Python/Node 三语言示例，密钥以占位符呈现（防泄露）。
     *
     * @param query 查询参数（appId 由接入层回填；keyId 可选）
     * @return 三语言代码片段
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 应用无启用密钥（PARAM_INVALID/BIZ-4001）
     */
    CodeSamplesRes samples(CodeSamplesQuery query);
}

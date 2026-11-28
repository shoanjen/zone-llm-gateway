package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.CodeSamplesQuery;
import com.zone.llmgateway.service.response.CodeSamplesRes;

/**
 * CodeGenService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface CodeGenService {

    CodeSamplesRes samples(CodeSamplesQuery query);
}

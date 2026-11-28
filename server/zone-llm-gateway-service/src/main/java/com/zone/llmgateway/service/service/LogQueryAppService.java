package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.LogPageReq;
import com.zone.llmgateway.service.response.LogDetailRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.RequestLogRes;

/**
 * LogQueryAppService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface LogQueryAppService {

    PageRes<RequestLogRes> page(LogPageReq q);

    LogDetailRes detail(String traceId);
}

package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.ProviderPageReq;
import com.zone.llmgateway.service.request.ProviderReq;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.ProviderRes;

/**
 * ProviderAdminService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface ProviderAdminService {

    PageRes<ProviderRes> page(ProviderPageReq req);

    ProviderRes create(ProviderReq req);

    ProviderRes update(ProviderReq req);

    DeletedRes delete(IdReq req);
}

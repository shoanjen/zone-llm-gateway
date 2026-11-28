package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.*;
import com.zone.llmgateway.service.response.ApiKeyRes;
import com.zone.llmgateway.service.response.AppRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.KeyIssuedRes;
import com.zone.llmgateway.service.response.PageRes;

/**
 * AppAdminService 用例契约（接口与实现分离：接口在本包、实现在 .impl 子包，对齐模板手册 §5.3）。
 * 出参一律 Res（模板 §5.4：实体不出应用层）。
 */
public interface AppAdminService {

    PageRes<AppRes> page(AppPageReq req);

    AppRes create(AppUpsertReq req);

    AppRes update(AppUpsertReq req);

    DeletedRes delete(IdReq req);

    AppRes setDefaultRoute(AppDefaultRouteReq req);

    PageRes<ApiKeyRes> keys(KeyPageReq req);

    KeyIssuedRes issueKey(KeyIssueReq req);

    ApiKeyRes setKeyRoute(KeyRouteReq req);

    ApiKeyRes setKeyOwner(KeyOwnerReq req);

    ApiKeyRes setKeyStatus(KeyStatusReq req);

    DeletedRes deleteKey(IdReq req);
}

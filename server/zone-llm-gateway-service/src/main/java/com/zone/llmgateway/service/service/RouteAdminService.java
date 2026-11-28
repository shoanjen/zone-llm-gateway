package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.RoutePageReq;
import com.zone.llmgateway.service.request.RouteTargetsReq;
import com.zone.llmgateway.service.request.RouteUpsertReq;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.RouteRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.RouteTargetRes;

import java.util.List;

/**
 * RouteAdminService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface RouteAdminService {

    PageRes<RouteRes> page(RoutePageReq req);

    RouteRes create(RouteUpsertReq req);

    RouteRes update(RouteUpsertReq req);

    List<RouteTargetRes> saveTargets(RouteTargetsReq req);

    DeletedRes delete(IdReq req);
}

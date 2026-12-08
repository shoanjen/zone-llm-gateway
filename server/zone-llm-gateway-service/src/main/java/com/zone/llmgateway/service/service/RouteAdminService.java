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

    /**
     * 路由分页：keyword 匹配 name/alias/remark（含候选链与引用计数投影）。
     *
     * @param req 分页与过滤参数
     * @return 路由页
     */
    PageRes<RouteRes> page(RoutePageReq req);

    /**
     * 创建路由：登记对外模型别名与容灾上限（alias 唯一，保存后 5s 热生效）。
     *
     * @param req 路由配置（alias 创建必填且不可改）
     * @return 创建后的路由
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 别名已存在（DATA_CONFLICT/BIZ-4005）
     */
    RouteRes create(RouteUpsertReq req);

    /**
     * 更新路由：修改名称/容灾上限等基础信息（候选链经 saveTargets 整链提交）。
     *
     * @param req 路由配置（id 必填）
     * @return 更新后的路由
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 路由不存在（DATA_NOT_FOUND/BIZ-4004）或别名冲突（DATA_CONFLICT/BIZ-4005）
     */
    RouteRes update(RouteUpsertReq req);

    /**
     * 整链替换容灾候选：以提交列表全量覆盖（先删后插，priority/weight 服务端归一）。
     *
     * @param req 路由 id 与候选列表
     * @return 替换后的候选链投影
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 路由/渠道/模型不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    List<RouteTargetRes> saveTargets(RouteTargetsReq req);

    /**
     * 删除路由：解除应用默认路由与密钥绑定引用（route-app-binding spec R4）。
     *
     * @param req 目标路由 id
     * @return 删除确认（id + resourceType）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 路由不存在（DATA_NOT_FOUND/BIZ-4004）
     */
    DeletedRes delete(IdReq req);
}

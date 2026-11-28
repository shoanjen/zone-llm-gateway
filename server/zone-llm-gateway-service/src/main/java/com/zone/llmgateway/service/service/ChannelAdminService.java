package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.*;
import com.zone.llmgateway.service.response.ChannelRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.ModelRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.ProbeRes;

import java.util.List;

/**
 * ChannelAdminService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface ChannelAdminService {

    PageRes<ChannelRes> page(ChannelPageReq req);

    ChannelRes create(ChannelUpsertReq req);

    ChannelRes update(ChannelUpsertReq req);

    DeletedRes delete(IdReq req);

    ChannelRes clone(IdReq req);

    List<ProbeRes> probeBatch(ProbeReq req);

    List<ModelRes> models(Long channelId);

    ModelRes createModel(ModelUpsertReq req);

    ModelRes updateModel(ModelUpsertReq req);

    DeletedRes deleteModel(IdReq req);
}

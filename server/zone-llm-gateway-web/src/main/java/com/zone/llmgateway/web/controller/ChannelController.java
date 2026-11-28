package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.*;
import com.zone.llmgateway.service.response.ChannelRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.ModelRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.ProbeRes;
import com.zone.llmgateway.service.service.ChannelAdminService;
import com.zone.llmgateway.web.audit.Audited;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 渠道与模型管理接入（FR-05/06、FR-25 / spec admin-api R3；动作式 POST）。
 */
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequiredArgsConstructor
public class ChannelController {

    private final ChannelAdminService channelAdminService;

    @PostMapping("/channels/page")
    public ZoneResult<PageRes<ChannelRes>> page(@Valid @RequestBody ChannelPageReq req) {
        var result = channelAdminService.page(req);
        return ZoneResult.ok(result);
    }

    @PostMapping("/channels/create")
    @Audited(action = "create_channel", resourceType = "channel")
    public ZoneResult<ChannelRes> create(@Valid @RequestBody ChannelUpsertReq req) {
        return ZoneResult.ok(channelAdminService.create(req));
    }

    @PostMapping("/channels/update")
    @Audited(action = "update_channel", resourceType = "channel")
    public ZoneResult<ChannelRes> update(@Valid @RequestBody ChannelUpsertReq req) {
        return ZoneResult.ok(channelAdminService.update(req));
    }

    @PostMapping("/channels/delete")
    @Audited(action = "delete_channel", resourceType = "channel")
    public ZoneResult<DeletedRes> delete(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(channelAdminService.delete(req));
    }

    @PostMapping("/channels/clone")
    @Audited(action = "clone_channel", resourceType = "channel")
    public ZoneResult<ChannelRes> clone(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(channelAdminService.clone(req));
    }

    @PostMapping("/channels/probe")
    public ZoneResult<List<ProbeRes>> probeBatch(@Valid @RequestBody(required = false) ProbeReq req) {
        return ZoneResult.ok(channelAdminService.probeBatch(req));
    }

    /**
     * 白名单：子资源模型列表（路径参数、无过滤字段）。
     */
    @GetMapping("/channels/{id}/models")
    public ZoneResult<List<ModelRes>> models(@PathVariable Long id) {
        return ZoneResult.ok(channelAdminService.models(id));
    }

    @PostMapping("/channels/models/create")
    @Audited(action = "create_model", resourceType = "model")
    public ZoneResult<ModelRes> createModel(@Valid @RequestBody ModelUpsertReq req) {
        return ZoneResult.ok(channelAdminService.createModel(req));
    }

    @PostMapping("/models/update")
    @Audited(action = "update_model", resourceType = "model")
    public ZoneResult<ModelRes> updateModel(@Valid @RequestBody ModelUpsertReq req) {
        return ZoneResult.ok(channelAdminService.updateModel(req));
    }

    @PostMapping("/models/delete")
    @Audited(action = "delete_model", resourceType = "model")
    public ZoneResult<DeletedRes> deleteModel(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(channelAdminService.deleteModel(req));
    }
}

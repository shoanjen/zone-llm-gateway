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
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 渠道与模型管理接入（FR-05/06、FR-25 / spec admin-api R3；动作式 POST）。
 */
@Tag(name = "渠道与模型", description = "上游渠道 CRUD/克隆/探活与渠道模型·单价维护（FR-05/06、FR-25 / spec admin-api R3）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.READ_ONLY})
@RequiredArgsConstructor
public class ChannelController {

    private final ChannelAdminService channelAdminService;

    /** 渠道分页：按关键字/状态/厂商检索上游渠道列表。 */
    @Operation(summary = "渠道分页：按关键字/状态/厂商检索上游渠道")
    @PostMapping("/channels/page")
    public ZoneResult<PageRes<ChannelRes>> page(@Valid @RequestBody ChannelPageReq req) {
        var result = channelAdminService.page(req);
        return ZoneResult.ok(result);
    }

    /** 创建渠道：登记 baseUrl/凭据模式/适配器（凭据三模式 ENV_REF/ENCRYPTED/NONE）。 */
    @Operation(summary = "创建渠道：登记 baseUrl/凭据模式/适配器")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/channels/create")
    @Audited(action = "create_channel", resourceType = "channel")
    public ZoneResult<ChannelRes> create(@Valid @RequestBody ChannelUpsertReq req) {
        return ZoneResult.ok(channelAdminService.create(req));
    }

    /** 更新渠道：修改连接与凭据信息（免重启换 key 走凭据文件 引用）。 */
    @Operation(summary = "更新渠道：修改连接与凭据信息（免重启换 key）")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/channels/update")
    @Audited(action = "update_channel", resourceType = "channel")
    public ZoneResult<ChannelRes> update(@Valid @RequestBody ChannelUpsertReq req) {
        return ZoneResult.ok(channelAdminService.update(req));
    }

    /** 删除渠道：候选链引用须先解除。 */
    @Operation(summary = "删除渠道：候选链引用须先解除")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/channels/delete")
    @Audited(action = "delete_channel", resourceType = "channel")
    public ZoneResult<DeletedRes> delete(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(channelAdminService.delete(req));
    }

    /** 克隆渠道：复制既有渠道配置，快速接入同厂商新环境。 */
    @Operation(summary = "克隆渠道：复制配置快速接入同厂商新环境")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/channels/clone")
    @Audited(action = "clone_channel", resourceType = "channel")
    public ZoneResult<ChannelRes> clone(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(channelAdminService.clone(req));
    }

    /** 批量探活：对渠道真实调用上游测活（不传 channelIds 即全部）。 */
    @Operation(summary = "批量探活：真实调用上游测活（缺省=全部渠道）")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/channels/probe")
    public ZoneResult<List<ProbeRes>> probeBatch(@Valid @RequestBody(required = false) ProbeReq req) {
        return ZoneResult.ok(channelAdminService.probeBatch(req));
    }

    /**
     * 渠道模型列表（GET 白名单）：列举指定渠道可用模型与单价。
     */
    @Operation(summary = "渠道模型列表（GET 白名单）：含单价与能力")
    @GetMapping("/channels/{id}/models")
    public ZoneResult<List<ModelRes>> models(@Parameter(description = "渠道 id") @PathVariable Long id) {
        return ZoneResult.ok(channelAdminService.models(id));
    }

    /** 模型分页：按渠道/关键字/能力检索（模型工作台数据源）。 */
    @Operation(summary = "模型分页：按渠道/关键字/能力检索（模型工作台）")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/models/page")
    public ZoneResult<PageRes<ModelRes>> pageModels(@Valid @RequestBody ModelsPageReq req) {
        return ZoneResult.ok(channelAdminService.pageModels(req));
    }

    /** 创建渠道模型：登记模型名/能力/进出单价（元/百万 tokens）。 */
    @Operation(summary = "创建渠道模型：登记模型名/能力/进出单价")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/channels/models/create")
    @Audited(action = "create_model", resourceType = "model")
    public ZoneResult<ModelRes> createModel(@Valid @RequestBody ModelUpsertReq req) {
        return ZoneResult.ok(channelAdminService.createModel(req));
    }

    /** 更新渠道模型：修改能力与单价（计量按事件时刻快照，调价不追溯）。 */
    @Operation(summary = "更新渠道模型：修改能力与单价（调价不追溯）")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/models/update")
    @Audited(action = "update_model", resourceType = "model")
    public ZoneResult<ModelRes> updateModel(@Valid @RequestBody ModelUpsertReq req) {
        return ZoneResult.ok(channelAdminService.updateModel(req));
    }

    /** 删除渠道模型：候选链与统计聚合的历史不受影响。 */
    @Operation(summary = "删除渠道模型：候选链与历史统计不受影响")
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/models/delete")
    @Audited(action = "delete_model", resourceType = "model")
    public ZoneResult<DeletedRes> deleteModel(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(channelAdminService.deleteModel(req));
    }
}


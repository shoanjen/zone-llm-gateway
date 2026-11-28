package com.zone.llmgateway.web.controller.dataplane;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.service.request.DataPlaneAuthCmd;
import com.zone.llmgateway.service.service.ModelQueryService;
import com.zone.middleware.common.util.ZoneIpUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 数据面 OpenAI 兼容模型端点（FR-02 / spec data-plane R3）：Controller 三件事，
 * 鉴权与快照投影在应用层 ModelQueryService（分层规范：Controller 只依赖应用层）。
 */
@RestController
@RequestMapping("${llm-gateway.data-plane.path-prefix:/v1}")
@RequiredArgsConstructor
public class ModelsController {

    private final ModelQueryService modelQueryService;

    @GetMapping("/models")
    public JSONObject models(HttpServletRequest request) {
        return modelQueryService.listModels(authCmd(request, null));
    }

    @GetMapping("/models/{alias}")
    public JSONObject model(@PathVariable String alias, HttpServletRequest request) {
        return modelQueryService.modelDetail(authCmd(request, alias));
    }

    private DataPlaneAuthCmd authCmd(HttpServletRequest request, String alias) {
        return new DataPlaneAuthCmd(request.getHeader("Authorization"), ZoneIpUtils.getClientIp(request), alias);
    }
}

package com.zone.llmgateway.service.service.impl;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.service.request.DataPlaneAuthCmd;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import com.zone.llmgateway.service.service.DataPlaneAuthService;
import com.zone.llmgateway.service.service.ModelQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collections;

/**
 * 数据面模型清单应用服务实现（FR-02 / spec data-plane R3）：鉴权 → 配置快照投影启用别名。
 */
@Service
@RequiredArgsConstructor
public class ModelQueryServiceImpl implements ModelQueryService {

    private final DataPlaneAuthService dataPlaneAuthService;
    private final com.zone.llmgateway.domain.repository.GatewayConfigRepository configRepository;
    /**
     * 模型对象的 created：路由没有创建时间字段，统一取服务启动时间的 Unix 秒（列表与详情共用）
     */
    private final long createdEpochSec = System.currentTimeMillis() / 1000;
    /** OpenAI 兼容模型清单（{"object":"list","data":[...]}； */
    @Override
    public JSONObject listModels(DataPlaneAuthCmd cmd) {
        return guard("listModels", () -> doListModels(cmd));
    }

    private JSONObject doListModels(DataPlaneAuthCmd cmd) {
        authenticate(cmd);
        JSONArray data = new JSONArray();
        for (var info : configRepository.snapshot().routesByAlias().values()) {
            data.add(modelEntry(info.route().getAlias()));
        }
        data.sort((a, b) -> String.valueOf(((JSONObject) a).get("id"))
                .compareTo(String.valueOf(((JSONObject) b).get("id"))));
        return new JSONObject().fluentPut("object", "list").fluentPut("data", data);
    }
    /** 单模型详情（OpenAI 兼容 model 对象； */
    @Override
    public JSONObject modelDetail(DataPlaneAuthCmd cmd) {
        return guard("modelDetail", () -> doModelDetail(cmd));
    }

    private JSONObject doModelDetail(DataPlaneAuthCmd cmd) {
        authenticate(cmd);
        var info = configRepository.snapshot().routesByAlias().get(cmd.alias());
        if (info == null) {
            throw new GatewayException(GatewayErrorCode.ROUTE_NOT_FOUND, "model not found: " + cmd.alias());
        }
        return modelEntry(cmd.alias());
    }

    private void authenticate(DataPlaneAuthCmd cmd) {
        PipelineContext ctx = dataPlaneAuthService.authenticate(cmd);
        // 鉴权即目标：通过校验即可（ctx 不参与后续投影）
    }

    private JSONObject modelEntry(String alias) {
        return new JSONObject()
                .fluentPut("id", alias)
                .fluentPut("object", "model")
                .fluentPut("created", createdEpochSec)
                .fluentPut("owned_by", "zone-llm-gateway");
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }

    private void guardRun(String method, Runnable action) {
        guard(method, () -> {
            action.run();
            return null;
        });
    }
}

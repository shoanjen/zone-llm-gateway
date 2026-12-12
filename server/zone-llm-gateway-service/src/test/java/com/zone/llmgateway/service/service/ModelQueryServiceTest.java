package com.zone.llmgateway.service.service;

import com.alibaba.fastjson2.JSONObject;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.repository.GatewayConfigRepository;
import com.zone.llmgateway.domain.valueobject.ConfigSnapshot;
import com.zone.llmgateway.domain.valueobject.RouteView;
import com.zone.llmgateway.service.request.DataPlaneAuthCmd;
import com.zone.llmgateway.service.service.impl.ModelQueryServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 数据面模型清单（OpenAI 兼容）：对象形态与 created 字段。
 */
class ModelQueryServiceTest {

    private final DataPlaneAuthService auth = mock(DataPlaneAuthService.class);
    private final GatewayConfigRepository config = mock(GatewayConfigRepository.class);
    private final ModelQueryService service = new ModelQueryServiceImpl(auth, config);

    @BeforeEach
    void stub() {
        when(auth.authenticate(any())).thenReturn(null);
        Route route = new Route();
        route.setId(1L);
        route.setAlias("glm-4-flash");
        route.setStatus(1);
        RouteView view = new RouteView(route, List.of());
        when(config.snapshot()).thenReturn(new ConfigSnapshot(
                Map.of(), Map.of(), Map.of("glm-4-flash", view), Map.of(1L, view), Map.of(), Map.of(), List.of(view)));
    }

    @Test
    void listModels_shouldExposeCreatedAsEpochSeconds() {
        long before = System.currentTimeMillis() / 1000 - 5;
        JSONObject model = service.listModels(new DataPlaneAuthCmd("Bearer sk-llm-x", "127.0.0.1", null, "/v1/models"))
                .getJSONArray("data").getJSONObject(0);
        assertEquals("model", model.getString("object"));
        assertEquals("zone-llm-gateway", model.getString("owned_by"));
        long created = model.getLongValue("created");
        long after = System.currentTimeMillis() / 1000;
        assertTrue(created >= before && created <= after, "created 应为服务启动时间的 Unix 秒，实际 " + created);
    }

    @Test
    void modelDetail_shouldExposeCreated() {
        JSONObject model = service.modelDetail(new DataPlaneAuthCmd("Bearer sk-llm-x", "127.0.0.1", "glm-4-flash", "/v1/models/x"));
        assertTrue(model.getLongValue("created") > 0);
    }
}

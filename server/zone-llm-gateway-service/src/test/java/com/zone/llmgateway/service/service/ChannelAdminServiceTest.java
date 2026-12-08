package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.entity.Channel;
import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.domain.gateway.ChannelCredentialResolver;
import com.zone.llmgateway.domain.gateway.UpstreamRegistry;
import com.zone.llmgateway.domain.repository.ChannelRepository;
import com.zone.llmgateway.domain.repository.ModelRepository;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.service.converter.ChannelConverter;
import com.zone.llmgateway.service.request.ChannelPageReq;
import com.zone.llmgateway.service.request.ModelsPageReq;
import com.zone.llmgateway.service.response.ChannelRes;
import com.zone.llmgateway.service.response.ModelRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.impl.ChannelAdminServiceImpl;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 渠道与模型管理用例（models/page 批次）：模型分页契约、渠道缺失定码、渠道列表 modelCount 合并。
 */
class ChannelAdminServiceTest {

    private final ChannelRepository channelRepository = mock(ChannelRepository.class);
    private final ModelRepository modelRepository = mock(ModelRepository.class);
    private final ChannelCredentialResolver credentialResolver = mock(ChannelCredentialResolver.class);
    private final UpstreamRegistry upstreamRegistry = mock(UpstreamRegistry.class);
    private final ChannelAdminService svc = new ChannelAdminServiceImpl(channelRepository, modelRepository,
            credentialResolver, upstreamRegistry, mock(ApplicationEventPublisher.class),
            TxTestSupport.passthrough(), new ChannelConverter());

    private Channel channel;
    private Model model;

    @BeforeEach
    void setUp() {
        channel = new Channel();
        channel.setId(5L);
        channel.setCode("zhipu-01");
        channel.setName("智谱 BigModel");
        channel.setProvider("zhipu");
        channel.setStatus(1);
        channel.setCredentialMode("ENV_REF");
        channel.setCredentialRef("ZHIPU_API_KEY");
        model = new Model();
        model.setId(7L);
        model.setChannelId(5L);
        model.setModelName("glm-4-flash");
        model.setCapability("chat");
        model.setContextLength(128000);
        model.setPriceIn(new BigDecimal("0.5"));
        model.setPriceOut(new BigDecimal("0.5"));
        model.setStatus(1);
    }

    @Test
    void modelsPage_shouldFilterAndPaginate() {
        ModelsPageReq req = new ModelsPageReq();
        req.setChannelId(5L);
        req.setKeyword("glm");
        req.setCapability("chat");
        when(channelRepository.requireById(5L)).thenReturn(channel);
        when(modelRepository.pageByChannel(new ModelRepository.ModelPageQuery(5L, req.getPage(), req.getSize(), "glm", "chat")))
                .thenReturn(new PageResult<>(List.of(model), 1));
        PageRes<ModelRes> out = svc.pageModels(req);
        assertEquals(1, out.total());
        assertEquals("glm-4-flash", out.records().get(0).modelName());
        assertEquals("chat", out.records().get(0).capability());
    }

    @Test
    void modelsPage_shouldThrowWhenChannelMissing() {
        ModelsPageReq req = new ModelsPageReq();
        req.setChannelId(99L);
        when(channelRepository.requireById(99L))
                .thenThrow(new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "渠道不存在"));
        assertThrows(ZoneBusinessException.class, () -> svc.pageModels(req));
    }

    @Test
    void channelsPage_shouldCarryModelCount() {
        Channel orphan = new Channel();
        orphan.setId(9L);
        orphan.setCode("mock-01");
        orphan.setName("Mock");
        orphan.setProvider("mock");
        orphan.setStatus(1);
        when(channelRepository.page(new PageQuery(1, 20, null)))
                .thenReturn(new PageResult<>(List.of(channel, orphan), 2));
        when(modelRepository.countByChannel()).thenReturn(Map.of(5L, 3L)); // 渠道 9 无模型
        PageRes<ChannelRes> out = svc.page(new ChannelPageReq());
        assertEquals(3, out.records().get(0).modelCount(), "有模型渠道计数");
        assertEquals(0, out.records().get(1).modelCount(), "无模型渠道计 0");
    }
}

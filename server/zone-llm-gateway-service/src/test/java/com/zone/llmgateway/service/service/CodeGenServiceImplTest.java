package com.zone.llmgateway.service.service;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.service.request.CodeSamplesQuery;
import com.zone.llmgateway.service.service.impl.CodeGenServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 接入代码示例的对外地址用例：读 llm-gateway.data-plane.public-base-url（默认 http://localhost:8215/v1 不变）。
 */
class CodeGenServiceImplTest {

    private final AppRepository appRepository = mock(AppRepository.class);
    private final ApiKeyRepository apiKeyRepository = mock(ApiKeyRepository.class);
    private final GatewayProperties props = new GatewayProperties();

    private CodeGenServiceImpl service() {
        return new CodeGenServiceImpl(appRepository, apiKeyRepository, props);
    }

    @Test
    void samples_defaultBase_shouldCarryLocalhost8215() {
        when(appRepository.requireById(anyLong())).thenReturn(null);
        when(apiKeyRepository.findFirstEnabledByApp(anyLong())).thenReturn(Optional.empty());
        CodeSamplesQuery query = new CodeSamplesQuery();
        query.setAppId(1L);
        var res = service().samples(query);
        assertTrue(res.curl().contains("http://localhost:8215/v1/chat/completions"), "缺省地址应保持: " + res.curl());
    }

    @Test
    void samples_customBase_shouldCarryConfiguredPrefix() {
        when(appRepository.requireById(anyLong())).thenReturn(null);
        when(apiKeyRepository.findFirstEnabledByApp(anyLong())).thenReturn(Optional.empty());
        props.getDataPlane().setPublicBaseUrl("https://gw.example.com/v1");
        CodeSamplesQuery query = new CodeSamplesQuery();
        query.setAppId(1L);
        var res = service().samples(query);
        assertTrue(res.curl().contains("https://gw.example.com/v1/chat/completions"), "自定义地址未生效: " + res.curl());
        assertTrue(!res.curl().contains("localhost:8215"), "旧地址残留: " + res.curl());
    }
}

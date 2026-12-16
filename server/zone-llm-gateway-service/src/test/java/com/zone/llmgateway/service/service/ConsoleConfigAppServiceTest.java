package com.zone.llmgateway.service.service;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.service.service.impl.ConsoleConfigAppServiceImpl;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 控制台运行时配置用例测试：双值下发、密钥空值归一空串。
 */
class ConsoleConfigAppServiceTest {

    private ConsoleConfigAppService service(String secret, String logPlatformUrl) {
        GatewayProperties props = new GatewayProperties();
        props.getConsole().setLogPlatformUrl(logPlatformUrl);
        return new ConsoleConfigAppServiceImpl(props, secret);
    }

    @Test
    void currentConfig_shouldCarryBothValues() {
        var res = service("secret-x", "http://g:4702").currentConfig();
        assertEquals("secret-x", res.signSecret());
        assertEquals("http://g:4702", res.logPlatformUrl());
    }

    @Test
    void currentConfig_nullSecret_shouldNormalizeToBlank() {
        var res = service(null, "").currentConfig();
        assertEquals("", res.signSecret());
        assertEquals("", res.logPlatformUrl());
    }
}

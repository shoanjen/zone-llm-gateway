package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.service.response.ConsoleConfigRes;
import com.zone.llmgateway.service.service.ConsoleConfigAppService;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.function.Supplier;

/**
 * 控制台运行时配置实现：签名密钥取 suite 签名链同源键（zone.middleware.security.sign.secret），
 * 日志平台地址取 llm-gateway.console.log-platform-url；密钥空值归一空串。
 */
@Service
public class ConsoleConfigAppServiceImpl implements ConsoleConfigAppService {

    private final GatewayProperties props;
    private final String signSecret;

    public ConsoleConfigAppServiceImpl(GatewayProperties props,
                                       @Value("${zone.middleware.security.sign.secret:}") String signSecret) {
        this.props = props;
        this.signSecret = signSecret;
    }

    @Override
    public ConsoleConfigRes currentConfig() {
        return guard("currentConfig", () -> doCurrentConfig());
    }

    private ConsoleConfigRes doCurrentConfig() {
        return new ConsoleConfigRes(signSecret == null ? "" : signSecret,
                props.getConsole().getLogPlatformUrl() == null ? "" : props.getConsole().getLogPlatformUrl());
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }
}

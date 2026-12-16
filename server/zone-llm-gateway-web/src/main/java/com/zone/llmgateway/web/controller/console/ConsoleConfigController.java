package com.zone.llmgateway.web.controller.console;

import com.zone.llmgateway.service.response.ConsoleConfigRes;
import com.zone.llmgateway.service.service.ConsoleConfigAppService;
import com.zone.middleware.common.result.ZoneResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 控制台运行时配置接入（批 1 开源适配）：只读、无签名链——签名密钥本身要下发给浏览器
 * （防第三方篡改/重放靠签名链，防阅读非本模型目标，安全边界同构建期 VITE 变量下发）。
 */
@Tag(name = "控制台配置", description = "控制台启动时拉取的运行时配置（只读）")
@RestController
@RequestMapping("/api/console/v1")
@RequiredArgsConstructor
public class ConsoleConfigController {

    private final ConsoleConfigAppService consoleConfigAppService;

    /** 控制台运行时配置（签名密钥与日志平台地址）。 */
    @Operation(summary = "控制台运行时配置（签名密钥与日志平台地址，只读）")
    @GetMapping("/config")
    public ZoneResult<ConsoleConfigRes> config() {
        return ZoneResult.ok(consoleConfigAppService.currentConfig());
    }
}

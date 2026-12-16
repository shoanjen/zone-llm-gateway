package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.response.ConsoleConfigRes;

/**
 * 控制台运行时配置用例（批 1 开源适配）：签名密钥与日志平台地址经只读端点下发，
 * 免去构建期把部署环境相关值打进前端产物。
 */
public interface ConsoleConfigAppService {

    /**
     * 当前控制台运行时配置。
     *
     * @return 签名密钥与日志平台地址（密钥 null 归一为空串）
     */
    ConsoleConfigRes currentConfig();
}

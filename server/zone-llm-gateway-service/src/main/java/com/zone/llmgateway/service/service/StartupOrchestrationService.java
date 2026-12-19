package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.StartupInitCmd;

/**
 * 启动编排用例（批 1）：按固定顺序执行首管理员初始化 → Playground 基础种子 → 演示数据导入，
 * 供启动流程（GatewayStartupRunner，落 web 适配层——分层守护下唯一可访问应用层的层）单点调用。
 */
public interface StartupOrchestrationService {

    /**
     * 执行启动初始化编排（主密钥守卫由装配根先行完成）。
     *
     * @param cmd 启动初始化命令（首管理员用户名/密码 + 演示数据开关）
     */
    void orchestrate(StartupInitCmd cmd);
}

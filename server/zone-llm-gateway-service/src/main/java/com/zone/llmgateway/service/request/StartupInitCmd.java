package com.zone.llmgateway.service.request;

/**
 * 启动初始化命令（装配根解析环境变量/配置后传入编排用例）。
 *
 * @param adminUsername 首管理员用户名
 * @param adminPassword 首管理员初始密码（空 = 管理员表为空时不创建）
 * @param demoSeed      是否导入演示数据
 */
public record StartupInitCmd(String adminUsername, String adminPassword, boolean demoSeed) {

    /** 首管理员初始化命令视图。 */
    public AdminInitCmd adminCmd() {
        return new AdminInitCmd(adminUsername, adminPassword);
    }
}

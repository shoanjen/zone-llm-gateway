package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.AdminInitCmd;

/**
 * 首管理员初始化用例（全新安装可用性）：管理员表为空且已配置初始密码时创建第一个管理员，
 * 否则跳过——已有管理员绝不因环境变量重启被覆盖。
 */
public interface FirstAdminAppService {

    /**
     * 确保首个管理员存在：空表且密码已配置 → 创建；表非空或密码未配置 → 跳过。
     *
     * @param cmd 初始化命令（用户名/密码）
     * @return true=本次创建；false=跳过（表非空、密码未配置或并发首启已建）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 用户名为空/超 32 字符，或密码 UTF-8 字节数不在 [8,72] 区间（PARAM_INVALID）
     */
    boolean ensureFirstAdmin(AdminInitCmd cmd);
}

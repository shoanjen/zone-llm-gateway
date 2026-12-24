package com.zone.llmgateway.common.error;

import com.zone.middleware.common.error.ZoneError;

/**
 * 网关自定义业务码（BIZ-7xxx 段，登记于 docs/错误码登记.md）：
 * 与旧管理面字符串错误类别一一对应（spec admin-api-contract「类别语义保持」）。
 */
public enum GatewayBizError implements ZoneError {

    /**
     * 旧码 route_not_found：绑定/默认路由不存在或已停用
     */
    ROUTE_NOT_FOUND("BIZ-7001", "路由不存在或已停用"),

    /**
     * 旧码 app_disabled 类管理面场景预留
     */
    APP_DISABLED("BIZ-7002", "应用已禁用"),

    /**
     * 旧码 invalid_api_key 类管理面场景预留（签发/密钥状态语义）
     */
    API_KEY_INVALID("BIZ-7003", "密钥无效或已停用"),

    /**
     * 身份源未配置/凭据无效/连通失败（登录、保存、同步）
     */
    IDENTITY_SOURCE_UNAVAILABLE("BIZ-7004", "身份源不可用（未配置、凭据无效或连通失败）"),

    /**
     * 最后一个启用中的平台管理员不可停用/降级
     */
    LAST_PLATFORM_ADMIN("BIZ-7005", "最后一个平台管理员不可停用或降级"),

    /**
     * 账号合并识别键冲突，需管理员裁决（外部登录被拒）
     */
    IDENTITY_MERGE_CONFLICT("BIZ-7006", "登录身份识别键冲突，请联系管理员处理"),

    /**
     * 初始化向导窗口已关闭（成员表非空后调用 setup 写端点）
     */
    SETUP_NOT_AVAILABLE("BIZ-7007", "系统已初始化，设置向导不可用"),

    /**
     * 预算参数非法（金额越界/阈值越界/硬停开启但未设预算；批 3a）
     */
    BUDGET_INVALID("BIZ-7008", "预算参数非法（金额/阈值越界或硬停未设预算）"),

    /**
     * 密钥限额字段非法（非正数/类型越界；批 3a，允许严于或宽于项目级、以更严者拒）
     */
    KEY_LIMIT_INVALID("BIZ-7009", "密钥限额字段非法"),

    /**
     * 申请状态非法（非待批/已领取/已处理；批 3b）
     */
    APPROVAL_STATE_INVALID("BIZ-7010", "申请状态非法（非待批或已领取/已处理）");

    private final String code;
    private final String message;

    GatewayBizError(String code, String message) {
        this.code = code;
        this.message = message;
    }

    /** 业务错误码（BIZ-7xxx 自定义段，如 ROUTE_NOT_FOUND）。
         *
         * @return 错误码字面量
         */
    @Override
    public String getCode() {
        return code;
    }

    /** 错误默认描述。
         *
         * @return 默认消息
         */
    @Override
    public String getMessage() {
        return message;
    }
}

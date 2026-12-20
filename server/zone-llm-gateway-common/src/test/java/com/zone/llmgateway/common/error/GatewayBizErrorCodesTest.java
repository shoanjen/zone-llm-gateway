package com.zone.llmgateway.common.error;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 管理面自定义错误码登记测试（批 2 T011）：新四码字面量与 docs/错误码登记.md 保持一致。
 */
class GatewayBizErrorCodesTest {

    @Test
    void identityCodes_registeredAsSpecified() {
        assertEquals("BIZ-7004", GatewayBizError.IDENTITY_SOURCE_UNAVAILABLE.getCode());
        assertEquals("BIZ-7005", GatewayBizError.LAST_PLATFORM_ADMIN.getCode());
        assertEquals("BIZ-7006", GatewayBizError.IDENTITY_MERGE_CONFLICT.getCode());
        assertEquals("BIZ-7007", GatewayBizError.SETUP_NOT_AVAILABLE.getCode());
    }
}

package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.web.audit.Audited;
import com.zone.llmgateway.service.response.DemoSeedRes;
import com.zone.llmgateway.service.service.DemoSeedAppService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 演示数据导入接入（批 1 开源适配；动作式 POST）。
 */
@Tag(name = "演示数据", description = "演示数据导入（demo- 前缀：mock 上游零外部请求零费用，幂等可重入）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
    @RequireRole({RequireRole.PLATFORM_ADMIN})
@RequiredArgsConstructor
public class DemoSeedController {

    private final DemoSeedAppService demoSeedAppService;

    /** 导入演示数据（幂等：demo- 前缀厂商已存在则跳过）。 */
    @Operation(summary = "导入演示数据（幂等：demo- 前缀厂商已存在则跳过）")
    @PostMapping("/demo/import")
    @Audited(action = "import_demo", resourceType = "demo")
    public ZoneResult<DemoSeedRes> importDemo() {
        return ZoneResult.ok(new DemoSeedRes(demoSeedAppService.importDemo()));
    }
}

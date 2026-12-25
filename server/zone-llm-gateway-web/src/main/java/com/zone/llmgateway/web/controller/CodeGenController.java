package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.CodeSamplesQuery;
import com.zone.llmgateway.service.response.CodeSamplesRes;
import com.zone.llmgateway.service.service.CodeGenService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 接入代码生成（FR-27 / spec admin-api R8/R9）：curl / Python / Node 三语言片段。
 */
@Tag(name = "接入代码", description = "按应用生成三语言接入示例（curl/Python/Node），密钥以占位符防泄露（FR-27 / spec admin-api R8/R9）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.READ_ONLY})
@RequiredArgsConstructor
public class CodeGenController {

    private final CodeGenService codeGenService;

    /**
     * 接入代码生成（GET 白名单）：keyId 经查询串 POJO 绑定，路径 id 回填（@PathVariable 为框架路径模板契约）。
     */
    @Operation(summary = "接入代码生成（GET 白名单）：curl/Python/Node 三语言片段")
    @GetMapping("/apps/{id}/code-samples")
    public ZoneResult<CodeSamplesRes> samples(@Parameter(description = "应用 id") @PathVariable Long id,
                                              @ParameterObject CodeSamplesQuery query) {
        query.setAppId(id);
        return ZoneResult.ok(codeGenService.samples(query));
    }
}

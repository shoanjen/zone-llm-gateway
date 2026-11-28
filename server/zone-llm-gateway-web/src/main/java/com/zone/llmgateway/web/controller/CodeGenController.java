package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.CodeSamplesQuery;
import com.zone.llmgateway.service.response.CodeSamplesRes;
import com.zone.llmgateway.service.service.CodeGenService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 接入代码生成（FR-27 / spec admin-api R8/R9）：curl / Python / Node 三语言片段。
 */
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequiredArgsConstructor
public class CodeGenController {

    private final CodeGenService codeGenService;

    /**
     * GET 白名单：keyId 经查询串 POJO 绑定，路径 id 回填（@PathVariable 为框架路径模板契约）。
     */
    @GetMapping("/apps/{id}/code-samples")
    public ZoneResult<CodeSamplesRes> samples(@PathVariable Long id, CodeSamplesQuery query) {
        query.setAppId(id);
        return ZoneResult.ok(codeGenService.samples(query));
    }
}

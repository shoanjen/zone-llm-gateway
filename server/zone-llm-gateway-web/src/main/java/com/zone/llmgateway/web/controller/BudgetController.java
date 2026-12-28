package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.web.audit.Audited;
import com.zone.llmgateway.service.request.BudgetPageReq;
import com.zone.llmgateway.service.request.BudgetSaveReq;
import com.zone.llmgateway.service.response.BudgetRowRes;
import com.zone.llmgateway.service.response.BudgetStatusSummaryRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.BudgetAdminService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 预算管控接入（批 3a US3）：动作式 POST + 签名链；平台管理员全量、团队管理员限本团队（服务层裁决）。
 */
@Tag(name = "预算管控", description = "团队/项目月度预算、三态状态灯、超预算硬停（批 3a US3）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.READ_ONLY})
@RequiredArgsConstructor
public class BudgetController {

    private final BudgetAdminService budgetAdminService;

    /** 预算分页：三态灯排序（OVER>WATCH>NORMAL），未设预算对象亦在列。 */
    @Operation(summary = "预算分页：三态灯与当月用量（批 3a）")
    @PostMapping("/budgets/page")
    public ZoneResult<PageRes<BudgetRowRes>> page(@Valid @RequestBody BudgetPageReq req) {
        return ZoneResult.ok(budgetAdminService.page(req));
    }

    /** 保存预算：null 保持现值、-1 解限；硬停未设预算拒绝（BIZ-7008）；保存即失效快照。 */
    @Operation(summary = "保存预算：回显最新状态灯（批 3a）")
    @PostMapping("/budgets/save")
    @Audited(action = "save_budget", resourceType = "budget")
    public ZoneResult<BudgetRowRes> save(@Valid @RequestBody BudgetSaveReq req) {
        return ZoneResult.ok(budgetAdminService.save(req));
    }

    /** 预算状态汇总：总览页预算条（触阈/超支计数；管理面角色即可见）。 */
    @Operation(summary = "预算状态汇总：总览预算条数据源（批 3a）")
    @PostMapping("/budgets/status")
    public ZoneResult<BudgetStatusSummaryRes> status() {
        return ZoneResult.ok(budgetAdminService.status());
    }
}

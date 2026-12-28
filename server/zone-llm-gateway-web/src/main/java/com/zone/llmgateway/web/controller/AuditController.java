package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.AuditPageReq;
import com.zone.llmgateway.service.response.AuditDetailRes;
import com.zone.llmgateway.service.response.AuditRowRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.AuditQueryService;
import com.zone.llmgateway.web.audit.Audited;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审计查询接入（批 4 US2）：只读面（PA/RO），无任何改删入口；
 * GET 白名单 +1：/audit/export.csv（签名链内、@Audited 自录例外——查询动作自身留痕）。
 */
@Tag(name = "操作审计", description = "管理操作审计台账查询/明细/导出（批 4，只读）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.READ_ONLY})
@RequiredArgsConstructor
public class AuditController {

    private final AuditQueryService auditQueryService;

    /** 审计分页：时间倒序 + id 次键；筛选矩阵（时间/操作者/动作/资源/结果/关键词）。 */
    @Operation(summary = "审计分页（PA/RO 只读）")
    @PostMapping("/audit/page")
    public ZoneResult<PageRes<AuditRowRes>> page(@Valid @RequestBody AuditPageReq req) {
        return ZoneResult.ok(auditQueryService.page(req));
    }

    /** 审计明细：summary 全量 + ip/req 全要素（只读弹层）。 */
    @Operation(summary = "审计明细（PA/RO 只读）")
    @PostMapping("/audit/detail")
    public ZoneResult<AuditDetailRes> detail(@Valid @RequestBody com.zone.llmgateway.service.request.IdReq req) {
        return ZoneResult.ok(auditQueryService.detail(req.getId()));
    }

    /** CSV 导出：与分页同筛选同口径；行数 >5 万拒（BIZ-4001）；导出动作自身亦留一条审计。 */
    @Operation(summary = "审计 CSV 导出（同筛选口径，5 万护栏）")
    @GetMapping("/audit/export.csv")
    @Audited(action = "export_audit_log", resourceType = "audit")
    public ResponseEntity<byte[]> exportCsv(com.zone.llmgateway.service.request.AuditPageReq req) {
        String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=operation-audit-" + stamp + ".csv")
                .contentType(MediaType.valueOf("text/csv;charset=UTF-8"))
                .body(auditQueryService.exportCsv(req));
    }
}

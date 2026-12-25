package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.AllocationReq;
import com.zone.llmgateway.service.request.KeyStatsPageReq;
import com.zone.llmgateway.service.request.MemberStatsReq;
import com.zone.llmgateway.service.request.RangeReq;
import com.zone.llmgateway.service.request.TrendReq;
import com.zone.llmgateway.service.response.*;
import com.zone.llmgateway.service.service.StatsService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 统计报表接入（FR-11 / FR-24 / spec admin-api R6；查询 POST 化，CSV 导出保留 GET 白名单）。
 */
@Tag(name = "统计与配额", description = "配额用量/总览/趋势/分组统计/成本核算与 CSV 导出（FR-11 / FR-24 / spec admin-api R6）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.READ_ONLY})
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;

    /** 配额用量：各应用日/月 token 用量对照配额上限。 */
    @Operation(summary = "配额用量：各应用日/月用量对照上限")
    @PostMapping("/quota/usage")
    public ZoneResult<List<QuotaAppRes>> quotaUsage() {
        return ZoneResult.ok(statsService.quotaUsage());
    }

    /** 今日总览：调用量/成功率/token/成本四项当日汇总。 */
    @Operation(summary = "今日总览：调用量/成功率/token/成本汇总")
    @PostMapping("/stats/overview")
    public ZoneResult<StatsOverviewRes> overview() {
        return ZoneResult.ok(statsService.overview());
    }

    /** 调用趋势：近 N 日按日聚合的调用量与 token 曲线。 */
    @Operation(summary = "调用趋势：近 N 日按日聚合曲线")
    @PostMapping("/stats/trend")
    public ZoneResult<List<TrendPointRes>> trend(@Valid @RequestBody TrendReq req) {
        return ZoneResult.ok(statsService.trend(req));
    }

    /** 按应用分组：区间内调用量/成功率/token/成本（应用维度）。 */
    @Operation(summary = "按应用分组：区间调用量/成功率/token/成本")
    @PostMapping("/stats/by-app")
    public ZoneResult<List<GroupRowRes>> byApp(@Valid @RequestBody RangeReq req) {
        return ZoneResult.ok(statsService.byApp(req));
    }

    /** 按模型分组：区间内调用量/成功率/token/成本（路由别名维度）。 */
    @Operation(summary = "按模型分组：区间调用量/成功率/token/成本")
    @PostMapping("/stats/by-model")
    public ZoneResult<List<GroupRowRes>> byModel(@Valid @RequestBody RangeReq req) {
        return ZoneResult.ok(statsService.byModel(req));
    }

    /** 按渠道分组：区间内调用量/成功率/token/成本（渠道维度）。 */
    @Operation(summary = "按渠道分组：区间调用量/成功率/token/成本")
    @PostMapping("/stats/by-channel")
    public ZoneResult<List<GroupRowRes>> byChannel(@Valid @RequestBody RangeReq req) {
        return ZoneResult.ok(statsService.byChannel(req));
    }

    /** 按团队分组：区间内团队维度调用量/成功率/token/成本（批 3a US1；范围按角色裁决）。 */
    @Operation(summary = "按团队分组：团队维度调用量/token/成本（批 3a）")
    @PostMapping("/stats/by-team")
    public ZoneResult<List<GroupRowRes>> byTeam(@Valid @RequestBody RangeReq req) {
        return ZoneResult.ok(statsService.byTeam(req));
    }

    /** 按成员分组：以事件时刻归属成员快照聚合（移交不改历史；未归因不出行）。 */
    @Operation(summary = "按成员分组：归属快照聚合用量（批 3a）")
    @PostMapping("/stats/by-member")
    public ZoneResult<List<MemberUsageRowRes>> byMember(@Valid @RequestBody MemberStatsReq req) {
        return ZoneResult.ok(statsService.byMember(req));
    }

    /** 按密钥明细分页：用量+三限额+今日 tokens；已删除密钥按快照回退展示。 */
    @Operation(summary = "按密钥明细：分页含限额状态（批 3a）")
    @PostMapping("/stats/by-key")
    public ZoneResult<PageRes<KeyUsageRowRes>> byKey(@Valid @RequestBody KeyStatsPageReq req) {
        return ZoneResult.ok(statsService.byKey(req));
    }

    /** 成本分摊：团队/项目/成员维度分摊行 + 未归因桶 + 合计（角色可见性在服务层裁决）。 */
    @Operation(summary = "成本分摊：维度行+未归因+合计（批 3a）")
    @PostMapping("/stats/allocation")
    public ZoneResult<AllocationRes> allocation(@Valid @RequestBody AllocationReq req) {
        return ZoneResult.ok(statsService.allocation(req));
    }

    /**
     * 分摊 CSV 导出（GET 白名单 +1）：行集/金额与页面一致（批 3a US2 场景 2）；from/to/groupBy POJO 绑定。
     */
    @Operation(summary = "分摊 CSV 导出（GET 白名单）：与页面同口径")
    @GetMapping("/stats/allocation/export.csv")
    public ResponseEntity<byte[]> exportAllocation(@ParameterObject AllocationReq allocationReq) {
        var headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8));
        headers.set("Content-Disposition", "attachment; filename=allocation.csv");
        return new ResponseEntity<>(statsService.exportAllocationCsv(allocationReq).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                headers, org.springframework.http.HttpStatus.OK);
    }

    /** 成本核算：按渠道×日期明细的成本分组（单价取事件时刻快照）。 */
    @Operation(summary = "成本核算：渠道×日期成本分组（单价快照）")
    @PostMapping("/stats/cost")
    public ZoneResult<GroupedRes> cost(@Valid @RequestBody RangeReq req) {
        return ZoneResult.ok(statsService.cost(req));
    }

    /**
     * CSV 导出（GET 白名单）：浏览器下载语义；from/to 经 POJO 绑定，行格式化在 StatsService。
     */
    @Operation(summary = "CSV 导出（GET 白名单）：成本报表下载")
    @GetMapping("/stats/cost/export.csv")
    public ResponseEntity<byte[]> exportCsv(@ParameterObject RangeReq rangeReq) {
        var headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8));
        headers.set("Content-Disposition", "attachment; filename=cost-report.csv");
        return new ResponseEntity<>(statsService.exportCostCsv(rangeReq).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                headers, org.springframework.http.HttpStatus.OK);
    }
}

package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.request.RangeReq;
import com.zone.llmgateway.service.request.TrendReq;
import com.zone.llmgateway.service.response.*;
import com.zone.llmgateway.service.service.StatsService;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 统计报表接入（FR-11 / FR-24 / spec admin-api R6；查询 POST 化，CSV 导出保留 GET 白名单）。
 */
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin}")
@ZoneSignCheck(requireLogin = true)   // 管理面签名鉴权链：签名 + 登录态（api-sign-auth）
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;

    @PostMapping("/quota/usage")
    public ZoneResult<List<QuotaAppRes>> quotaUsage() {
        return ZoneResult.ok(statsService.quotaUsage());
    }

    @PostMapping("/stats/overview")
    public ZoneResult<StatsOverviewRes> overview() {
        return ZoneResult.ok(statsService.overview());
    }

    @PostMapping("/stats/trend")
    public ZoneResult<List<TrendPointRes>> trend(@Valid @RequestBody TrendReq req) {
        return ZoneResult.ok(statsService.trend(req));
    }

    @PostMapping("/stats/by-app")
    public ZoneResult<List<GroupRowRes>> byApp(@Valid @RequestBody RangeReq req) {
        return ZoneResult.ok(statsService.byApp(req));
    }

    @PostMapping("/stats/by-model")
    public ZoneResult<List<GroupRowRes>> byModel(@Valid @RequestBody RangeReq req) {
        return ZoneResult.ok(statsService.byModel(req));
    }

    @PostMapping("/stats/by-channel")
    public ZoneResult<List<GroupRowRes>> byChannel(@Valid @RequestBody RangeReq req) {
        return ZoneResult.ok(statsService.byChannel(req));
    }

    @PostMapping("/stats/cost")
    public ZoneResult<GroupedRes> cost(@Valid @RequestBody RangeReq req) {
        return ZoneResult.ok(statsService.cost(req));
    }

    /**
     * GET 白名单：CSV 导出（浏览器下载语义；from/to 经 POJO 绑定，行格式化在 StatsService）。
     */
    @GetMapping("/stats/cost/export.csv")
    public ResponseEntity<byte[]> exportCsv(RangeReq rangeReq) {
        var headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8));
        headers.set("Content-Disposition", "attachment; filename=cost-report.csv");
        return new ResponseEntity<>(statsService.exportCostCsv(rangeReq).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                headers, org.springframework.http.HttpStatus.OK);
    }
}

package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.service.request.ApprovalActReq;
import com.zone.llmgateway.service.request.ApprovalPageReq;
import com.zone.llmgateway.service.request.ApprovalRejectReq;
import com.zone.llmgateway.service.request.QuotaSubmitReq;
import com.zone.llmgateway.service.response.ApprovalRowRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.PendingCountRes;
import com.zone.llmgateway.service.service.ApprovalService;
import com.zone.llmgateway.web.audit.Audited;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 审批台接入（批 3b）：待批分页/批准/驳回/计数 + 提额提交。范围由角色裁决（PA/RO 全量、TA 管辖团队）。
 */
@Tag(name = "审批", description = "准入/提额申请的提交与处理（批 3b）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck(requireLogin = true)
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.READ_ONLY})
@RequiredArgsConstructor
public class ApprovalController {

    private final ApprovalService approvalService;

    /** 审批台分页：类型/项目/状态筛选，默认待批；范围按角色。 */
    @Operation(summary = "审批台分页（范围按角色裁决）")
    @PostMapping("/approvals/page")
    public ZoneResult<PageRes<ApprovalRowRes>> page(@Valid @RequestBody ApprovalPageReq req) {
        var p = approvalService.page(req, scopeTeams());
        return ZoneResult.ok(new PageRes<>(p.records(), p.total()));
    }

    /** 批准：提额即时生效；接入进入待领取（领取即签发）。 */
    @Operation(summary = "批准申请（CAS 幂等）")
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN})
    @PostMapping("/approvals/approve")
    @Audited(action = "approve_request", resourceType = "approval")
    public ZoneResult<ApprovalRowRes> approve(@Valid @RequestBody ApprovalActReq req) {
        return ZoneResult.ok(approvalService.approve(req, currentMemberId()));
    }

    /** 驳回：理由必填。 */
    @Operation(summary = "驳回申请（理由必填）")
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN})
    @PostMapping("/approvals/reject")
    @Audited(action = "reject_request", resourceType = "approval")
    public ZoneResult<ApprovalRowRes> reject(@Valid @RequestBody ApprovalRejectReq req) {
        return ZoneResult.ok(approvalService.reject(req, currentMemberId()));
    }

    /** 提额申请提交（申请人自助）。 */
    @Operation(summary = "提交提额申请（仅上调）")
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.MEMBER})
    @PostMapping("/approvals/quota-submit")
    @Audited(action = "submit_quota_request", resourceType = "approval")
    public ZoneResult<ApprovalRowRes> submitQuota(@Valid @RequestBody QuotaSubmitReq req) {
        return ZoneResult.ok(approvalService.submitQuota(req, currentMemberId()));
    }

    /** 待批计数（顶栏徽标源）。 */
    @Operation(summary = "待批计数（徽标）")
    @PostMapping("/approvals/pending-count")
    public ZoneResult<PendingCountRes> pendingCount() {
        return ZoneResult.ok(new PendingCountRes(approvalService.pendingCount(scopeTeams())));
    }

    /** 角色范围：PA/RO=null 全量；TA=管辖团队；其余（理论不可达）空列表。 */
    private static List<Long> scopeTeams() {
        ActorContext actor = ActorContextHolder.current();
        if (actor == null || actor.isPlatformAdmin()
                || ActorContext.MemberRoles.READ_ONLY.equals(actor.globalRole())) {
            return null;
        }
        return actor.managedTeamIds();
    }

    private static long currentMemberId() {
        ActorContext actor = ActorContextHolder.current();
        return actor == null ? 0L : actor.memberId();
    }
}

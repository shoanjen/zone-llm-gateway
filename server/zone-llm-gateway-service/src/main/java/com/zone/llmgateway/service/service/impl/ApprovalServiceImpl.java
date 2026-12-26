package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.ApprovalRequest;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.ApprovalQuery;
import com.zone.llmgateway.domain.repository.ApprovalRequestRepository;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.valueobject.ActorContext;
import com.zone.llmgateway.domain.valueobject.ApprovalStatus;
import com.zone.llmgateway.domain.valueobject.ApprovalType;
import com.zone.llmgateway.service.manager.ActorContextHolder;
import com.zone.llmgateway.service.manager.KeyIssuer;
import com.zone.llmgateway.service.request.ApprovalActReq;
import com.zone.llmgateway.service.request.ApprovalPageReq;
import com.zone.llmgateway.service.request.ApprovalRejectReq;
import com.zone.llmgateway.service.request.KeyIssueReq;
import com.zone.llmgateway.service.request.QuotaSubmitReq;
import com.zone.llmgateway.service.response.ApprovalRowRes;
import com.zone.llmgateway.service.response.KeyIssuedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.ApprovalService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 审批用例实现（批 3b）：提交快照载荷、CAS 决策（并发双批仅一次生效）、
 * 领取即签发（明文一次性，D2）、提额生效走 AppRepository.setQuota（与决策同事务由 CAS 单写者保证）。
 */
@Service
@RequiredArgsConstructor
public class ApprovalServiceImpl implements ApprovalService {

    /** 接入批准后的领取窗口（天） */
    private static final long CLAIM_WINDOW_DAYS = 7;

    private final ApprovalRequestRepository approvalRepository;
    private final AppRepository appRepository;
    private final MemberRepository memberRepository;
    private final KeyIssuer keyIssuer;
    private final org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    @Override
    public ApprovalRowRes submitKeyIssue(KeyIssueReq req, long applicantId) {
        return guard("submitKeyIssue", () -> {
            App app = appRepository.requireById(req.getAppId());
            if (approvalRepository.existsPending(req.getAppId(), ApprovalType.KEY_ISSUE.name(), applicantId, null)) {
                throw new ZoneBusinessException(GatewayBizError.APPROVAL_STATE_INVALID, "已有在途接入申请，勿重复提交");
            }
            Map<String, Object> payload = new HashMap<>();
            payload.put("name", req.getName());
            payload.put("owner", req.getOwner());
            payload.put("routeId", req.getRouteId());
            payload.put("expireAt", req.getExpireAt() == null ? null : req.getExpireAt().toString());
            payload.put("qpmLimit", req.getQpmLimit());
            payload.put("concurrencyLimit", req.getConcurrencyLimit());
            payload.put("dailyTokenQuota", req.getDailyTokenQuota());
            ApprovalRequest r = new ApprovalRequest();
            r.setType(ApprovalType.KEY_ISSUE);
            r.setAppId(app.getId());
            r.setTeamId(app.getTeamId());
            r.setApplicantMemberId(applicantId);
            r.setStatus(ApprovalStatus.PENDING);
            r.setPendingFlag(1);
            r.setPayload(payload);
            return toRow(approvalRepository.save(r));
        });
    }

    @Override
    public ApprovalRowRes submitQuota(QuotaSubmitReq req, long applicantId) {
        return guard("submitQuota", () -> {
            App app = appRepository.requireById(req.getAppId());
            BigDecimal current = currentValue(app, req.getField());
            if (current.signum() == 0) {
                // 0=不限（token 配额）或未设（预算）：申请正值实为加限/降级而非提额，拒绝走审批
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID,
                        "现值为不限或未设置，不适用提额申请（调整请联系管理员直接编辑）");
            }
            if (req.getDesiredValue().compareTo(current) <= 0) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID,
                        "提额目标须大于现值（下调走直接编辑）: 现值 " + current + " 申请 " + req.getDesiredValue());
            }
            if (approvalRepository.existsPending(req.getAppId(), ApprovalType.QUOTA_INCREASE.name(), applicantId, req.getField())) {
                throw new ZoneBusinessException(GatewayBizError.APPROVAL_STATE_INVALID, "该字段已有在途提额申请");
            }
            Map<String, Object> payload = new HashMap<>();
            payload.put("field", req.getField());
            payload.put("currentValue", current);
            payload.put("desiredValue", req.getDesiredValue());
            payload.put("reason", req.getReason());
            ApprovalRequest r = new ApprovalRequest();
            r.setType(ApprovalType.QUOTA_INCREASE);
            r.setAppId(app.getId());
            r.setTeamId(app.getTeamId());
            r.setApplicantMemberId(applicantId);
            r.setStatus(ApprovalStatus.PENDING);
            r.setPendingFlag(1);
            r.setField(req.getField());
            r.setPayload(payload);
            return toRow(approvalRepository.save(r));
        });
    }

    @Override
    public ApprovalRowRes approve(ApprovalActReq req, long approverId) {
        return guard("approve", () -> {
            ApprovalRequest r = requirePending(req.getId());
            assertDecisionScope(r);
            LocalDateTime claimUntil = r.getType() == ApprovalType.KEY_ISSUE
                    ? LocalDateTime.now().plusDays(CLAIM_WINDOW_DAYS) : null;
            if (!approvalRepository.decide(req.getId(), ApprovalStatus.APPROVED, approverId, null, claimUntil)) {
                throw new ZoneBusinessException(GatewayBizError.APPROVAL_STATE_INVALID, "申请已被处理（并发双批仅一次生效）");
            }
            if (r.getType() == ApprovalType.QUOTA_INCREASE) {
                Object desired = r.getPayload().get("desiredValue");
                appRepository.setQuota(r.getAppId(), r.getField(), new BigDecimal(String.valueOf(desired)));
            }
            r.setStatus(ApprovalStatus.APPROVED);
            r.setApproverMemberId(approverId);
            r.setClaimExpireAt(claimUntil);
            return toRow(r);
        });
    }

    @Override
    public ApprovalRowRes reject(ApprovalRejectReq req, long approverId) {
        return guard("reject", () -> {
            assertDecisionScope(requirePending(req.getId()));
            if (!approvalRepository.decide(req.getId(), ApprovalStatus.REJECTED, approverId, req.getReason(), null)) {
                throw new ZoneBusinessException(GatewayBizError.APPROVAL_STATE_INVALID, "申请已被处理");
            }
            ApprovalRequest r = approvalRepository.findById(req.getId());
            return toRow(r);
        });
    }

    @Override
    public ApprovalRowRes cancel(ApprovalActReq req, long applicantId) {
        return guard("cancel", () -> {
            ApprovalRequest r = requirePending(req.getId());
            if (!r.getApplicantMemberId().equals(applicantId)) {
                throw new ZoneBusinessException(BusinessError.FORBIDDEN, "仅申请人本人可撤回");
            }
            if (!approvalRepository.cancel(req.getId())) {
                throw new ZoneBusinessException(GatewayBizError.APPROVAL_STATE_INVALID, "申请已被处理");
            }
            r.setStatus(ApprovalStatus.CANCELLED);
            return toRow(r);
        });
    }

    @Override
    public KeyIssuedRes claim(ApprovalActReq req, long applicantId) {
        return guard("claim", () -> {
            ApprovalRequest r = approvalRepository.findById(req.getId());
            if (r == null) {
                throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "申请不存在: " + req.getId());
            }
            if (!r.getApplicantMemberId().equals(applicantId)) {
                throw new ZoneBusinessException(BusinessError.FORBIDDEN, "仅申请人本人可领取");
            }
            if (r.getStatus() == ApprovalStatus.APPROVED && !r.canClaim() && r.getClaimExpireAt() != null
                    && r.getClaimExpireAt().isBefore(LocalDateTime.now())) {
                approvalRepository.expireOverdueClaims();
                throw new ZoneBusinessException(GatewayBizError.APPROVAL_STATE_INVALID, "领取窗口已过，请重新申请");
            }
            if (!r.canClaim()) {
                throw new ZoneBusinessException(GatewayBizError.APPROVAL_STATE_INVALID,
                        "当前状态不可领取（需已通过且未领取且在窗口内）: " + r.getStatus());
            }
            // CAS 领取与签发同事务：签发失败（如窗口期内路由被停用）回滚 claimed，领取权不被吞（终审红线③）
            return transactionTemplate.execute(tx -> {
                if (!approvalRepository.claim(req.getId())) {
                    throw new ZoneBusinessException(GatewayBizError.APPROVAL_STATE_INVALID, "已被领取（并发仅一次）");
                }
                Object routeIdRaw = r.getPayload().get("routeId");
                Long routeId = routeIdRaw == null ? null : Long.valueOf(String.valueOf(routeIdRaw));
                Integer qpm = num(r.getPayload().get("qpmLimit"));
                Integer conc = num(r.getPayload().get("concurrencyLimit"));
                Long daily = r.getPayload().get("dailyTokenQuota") == null ? null
                        : Long.valueOf(String.valueOf(r.getPayload().get("dailyTokenQuota")));
                LocalDateTime expireAt = r.getPayload().get("expireAt") == null ? null
                        : LocalDateTime.parse(String.valueOf(r.getPayload().get("expireAt")));
                return keyIssuer.issue(r.getAppId(), String.valueOf(r.getPayload().get("name")),
                        r.getPayload().get("owner") == null ? null : String.valueOf(r.getPayload().get("owner")),
                        routeId, expireAt, qpm, conc, daily,
                        applicantId, applicantId, "approval:" + r.getId());
            });
        });
    }

    @Override
    public PageRes<ApprovalRowRes> page(ApprovalPageReq req, List<Long> scopeTeamIds) {
        return guard("page", () -> {
            ApprovalStatus status = req.getStatus() == null || req.getStatus().isBlank()
                    ? ApprovalStatus.PENDING : ApprovalStatus.valueOf(req.getStatus());
            ApprovalQuery q = new ApprovalQuery(scopeTeamIds,
                    req.getType() == null || req.getType().isBlank() ? null : req.getType(),
                    status, req.getPage(), req.getSize());
            PageResult<ApprovalRequest> p = approvalRepository.pageByScope(q);
            return new PageRes<>(rows(p.records()), p.total());
        });
    }

    @Override
    public PageResult<ApprovalRowRes> pageMine(long applicantId, long page, long size) {
        return guard("pageMine", () -> {
            PageResult<ApprovalRequest> p = approvalRepository.pageByApplicant(applicantId, page, size);
            return new PageResult<>(rows(p.records()), p.total());
        });
    }

    @Override
    public long pendingCount(List<Long> scopeTeamIds) {
        return guard("pendingCount", () -> approvalRepository.pageByScope(
                new ApprovalQuery(scopeTeamIds, null, ApprovalStatus.PENDING, 1, 1)).total());
    }

    private ApprovalRequest requirePending(long id) {
        ApprovalRequest r = approvalRepository.findById(id);
        if (r == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "申请不存在: " + id);
        }
        if (!r.canApprove()) {
            throw new ZoneBusinessException(GatewayBizError.APPROVAL_STATE_INVALID, "申请非待批状态: " + r.getStatus());
        }
        return r;
    }

    /** 决策范围（批 3b US4）：PA 恒放行；TA 限管辖团队——跨团队按 id 直批/直驳拒 BIZ-4003；无 actor=系统路径放行。 */
    private static void assertDecisionScope(ApprovalRequest r) {
        ActorContext actor = ActorContextHolder.current();
        if (actor == null || actor.inScope(r.getTeamId())) {
            return;
        }
        throw new ZoneBusinessException(BusinessError.FORBIDDEN, "无权处理该团队的审批申请");
    }

    private static BigDecimal currentValue(App app, String field) {
        return switch (field) {
            case "MONTHLY_QUOTA" -> BigDecimal.valueOf(app.getMonthlyTokenQuota() == null ? 0L : app.getMonthlyTokenQuota());
            case "DAILY_QUOTA" -> BigDecimal.valueOf(app.getDailyTokenQuota() == null ? 0L : app.getDailyTokenQuota());
            case "BUDGET" -> app.getBudgetLimit() == null ? BigDecimal.ZERO : app.getBudgetLimit();
            default -> throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "未知提额字段: " + field);
        };
    }

    private static Integer num(Object v) {
        return v == null ? null : Integer.valueOf(String.valueOf(v));
    }

    /** 批量解析成员名（单页一次 findByIds，防 N+1）。 */
    private List<ApprovalRowRes> rows(List<ApprovalRequest> rs) {
        List<Long> ids = rs.stream().flatMap(r -> java.util.stream.Stream.of(r.getApplicantMemberId(), r.getApproverMemberId()))
                .filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, String> names = new HashMap<>();
        for (Member m : memberRepository.findByIds(ids)) {
            names.put(m.getId(), m.getName());
        }
        return rs.stream().map(r -> toRow(r, names)).toList();
    }

    private ApprovalRowRes toRow(ApprovalRequest r) {
        Map<Long, String> names = new HashMap<>();
        for (Member m : memberRepository.findByIds(java.util.stream.Stream
                .of(r.getApplicantMemberId(), r.getApproverMemberId()).filter(java.util.Objects::nonNull).distinct().toList())) {
            names.put(m.getId(), m.getName());
        }
        return toRow(r, names);
    }

    private ApprovalRowRes toRow(ApprovalRequest r, Map<Long, String> memberNames) {
        App app = appRepository.findById(r.getAppId());
        return new ApprovalRowRes(r.getId(), r.getType().name(), r.getAppId(),
                app == null ? null : app.getName(), r.getTeamId(), r.getApplicantMemberId(),
                memberNames.getOrDefault(r.getApplicantMemberId(), "成员#" + r.getApplicantMemberId()),
                r.getStatus().name(), r.getClaimed() != null && r.getClaimed() == 1,
                r.getPayload(), r.getApproverMemberId() == null ? null
                        : memberNames.getOrDefault(r.getApproverMemberId(), "成员#" + r.getApproverMemberId()),
                r.getDecidedAt(), r.getRejectReason(), r.getClaimExpireAt(), r.getCreatedAt());
    }

    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }
}

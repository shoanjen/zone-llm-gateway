package com.zone.llmgateway.infrastructure.persistence.translator;

import com.zone.llmgateway.domain.entity.ApprovalRequest;
import com.zone.llmgateway.domain.valueobject.ApprovalStatus;
import com.zone.llmgateway.domain.valueobject.ApprovalType;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApprovalRequestDO;
import com.zone.middleware.common.util.JsonUtil;

import java.util.Map;

/**
 * DO ↔ 领域实体转换器：GwApprovalRequestDO ↔ ApprovalRequest（载荷 JSON 字符串单点读写，JsonUtil 收口）。
 */
public final class GwApprovalRequestTranslator {

    private GwApprovalRequestTranslator() {
    }

    @SuppressWarnings("unchecked")
    public static ApprovalRequest toEntity(GwApprovalRequestDO d) {
        if (d == null) {
            return null;
        }
        ApprovalRequest e = new ApprovalRequest();
        e.setId(d.getId());
        e.setType(d.getType() == null ? null : ApprovalType.valueOf(d.getType()));
        e.setAppId(d.getAppId());
        e.setTeamId(d.getTeamId());
        e.setApplicantMemberId(d.getApplicantMemberId());
        e.setStatus(d.getStatus() == null ? null : ApprovalStatus.valueOf(d.getStatus()));
        e.setPayload(d.getPayload() == null ? Map.of() : JsonUtil.fromJson(d.getPayload(), Map.class));
        e.setField(d.getField());
        e.setPendingFlag(d.getPendingFlag());
        e.setApproverMemberId(d.getApproverMemberId());
        e.setDecidedAt(d.getDecidedAt());
        e.setRejectReason(d.getRejectReason());
        e.setClaimExpireAt(d.getClaimExpireAt());
        e.setClaimed(d.getClaimed());
        e.setCreatedAt(d.getCreatedAt());
        return e;
    }

    public static GwApprovalRequestDO toDo(ApprovalRequest e) {
        if (e == null) {
            return null;
        }
        GwApprovalRequestDO d = new GwApprovalRequestDO();
        d.setId(e.getId());
        d.setType(e.getType() == null ? null : e.getType().name());
        d.setAppId(e.getAppId());
        d.setTeamId(e.getTeamId());
        d.setApplicantMemberId(e.getApplicantMemberId());
        d.setStatus(e.getStatus() == null ? null : e.getStatus().name());
        d.setPayload(e.getPayload() == null ? null : JsonUtil.toJson(e.getPayload()));
        d.setField(e.getField());
        d.setPendingFlag(e.getPendingFlag());
        d.setApproverMemberId(e.getApproverMemberId());
        d.setDecidedAt(e.getDecidedAt());
        d.setRejectReason(e.getRejectReason());
        d.setClaimExpireAt(e.getClaimExpireAt());
        d.setClaimed(e.getClaimed());
        d.setCreatedAt(e.getCreatedAt());
        return d;
    }
}

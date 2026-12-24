package com.zone.llmgateway.domain.entity;

import com.zone.llmgateway.domain.valueobject.ApprovalStatus;
import com.zone.llmgateway.domain.valueobject.ApprovalType;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 批 3b：申请单状态机谓词（canApprove/canCancel/canClaim/isTerminal）。
 */
class ApprovalRequestTest {

    private ApprovalRequest req(ApprovalType type, ApprovalStatus status) {
        ApprovalRequest r = new ApprovalRequest();
        r.setType(type);
        r.setStatus(status);
        return r;
    }

    @Test
    void pending_canApproveAndCancel_onlyWhilePending() {
        ApprovalRequest r = req(ApprovalType.KEY_ISSUE, ApprovalStatus.PENDING);
        assertTrue(r.canApprove());
        assertTrue(r.canCancel());
        assertFalse(r.canClaim());
        r.setStatus(ApprovalStatus.APPROVED);
        assertFalse(r.canApprove(), "已处理不可再批");
        assertFalse(r.canCancel());
    }

    @Test
    void claim_requiresApprovedKeyIssueUnclaimedWithinWindow() {
        ApprovalRequest r = req(ApprovalType.KEY_ISSUE, ApprovalStatus.APPROVED);
        r.setClaimExpireAt(LocalDateTime.now().plusDays(6));
        r.setClaimed(null);
        assertTrue(r.canClaim(), "claimed=null 即未领取，可领");
        r.setClaimed(0);
        assertTrue(r.canClaim());
        r.setClaimExpireAt(LocalDateTime.now().minusMinutes(1));
        assertFalse(r.canClaim(), "过领取窗口不可领");
        r.setClaimExpireAt(LocalDateTime.now().plusDays(1));
        r.setClaimed(1);
        assertFalse(r.canClaim(), "已领取不可重复");
        ApprovalRequest q = req(ApprovalType.QUOTA_INCREASE, ApprovalStatus.APPROVED);
        q.setClaimed(0);
        q.setClaimExpireAt(LocalDateTime.now().plusDays(1));
        assertFalse(q.canClaim(), "提额无领取语义");
    }

    @Test
    void terminalStates() {
        assertTrue(ApprovalStatus.REJECTED.isTerminal());
        assertTrue(ApprovalStatus.CANCELLED.isTerminal());
        assertTrue(ApprovalStatus.EXPIRED.isTerminal());
        assertTrue(ApprovalStatus.APPROVED.isTerminal());
        assertFalse(ApprovalStatus.PENDING.isTerminal());
    }

    @Test
    void typeValues() {
        assertEquals(2, ApprovalType.values().length);
        assertEquals("KEY_ISSUE", ApprovalType.KEY_ISSUE.name());
        assertEquals("QUOTA_INCREASE", ApprovalType.QUOTA_INCREASE.name());
    }
}

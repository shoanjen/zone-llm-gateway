package com.zone.llmgateway.domain.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 批 3b A1 基线：门槛默认关＝即时签发语义；开启后谓词转申请路径。
 */
class AppApprovalGateTest {

    @Test
    void defaults_closed_meansInstantSemantics() {
        App a = new App();
        a.setId(1L);
        assertFalse(a.requiresApprovalForKeyIssue(), "默认 null/0 必须=不需审批（存量零感知红线）");
        assertFalse(a.requiresApprovalForQuotaIncrease());
    }

    @Test
    void gates_areIndependent() {
        App a = new App();
        a.setId(1L);
        a.setApprovalKeyIssue(1);
        a.setApprovalQuotaIncrease(0);
        assertTrue(a.requiresApprovalForKeyIssue());
        assertFalse(a.requiresApprovalForQuotaIncrease(), "两门槛互不串扰");
        a.setApprovalKeyIssue(0);
        a.setApprovalQuotaIncrease(1);
        assertFalse(a.requiresApprovalForKeyIssue());
        assertTrue(a.requiresApprovalForQuotaIncrease());
    }
}

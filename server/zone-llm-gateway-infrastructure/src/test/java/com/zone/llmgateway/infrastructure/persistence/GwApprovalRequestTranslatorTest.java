package com.zone.llmgateway.infrastructure.persistence;

import com.zone.llmgateway.domain.entity.ApprovalRequest;
import com.zone.llmgateway.domain.valueobject.ApprovalStatus;
import com.zone.llmgateway.domain.valueobject.ApprovalType;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApprovalRequestDO;
import com.zone.llmgateway.infrastructure.persistence.translator.GwApprovalRequestTranslator;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 批 3b：申请单 DO↔实体往返（枚举映射 + 载荷 JSON 字符串化 + pending_flag NULL 语义）。
 */
class GwApprovalRequestTranslatorTest {

    @Test
    void roundTrip_keyIssue() {
        ApprovalRequest e = new ApprovalRequest();
        e.setId(9L);
        e.setType(ApprovalType.KEY_ISSUE);
        e.setAppId(2L);
        e.setTeamId(1L);
        e.setApplicantMemberId(7L);
        e.setStatus(ApprovalStatus.PENDING);
        e.setPayload(Map.of("name", "ci-bot", "qpmLimit", 10));
        e.setPendingFlag(1);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        e.setCreatedAt(now);
        GwApprovalRequestDO d = GwApprovalRequestTranslator.toDo(e);
        assertEquals("KEY_ISSUE", d.getType());
        assertEquals("PENDING", d.getStatus());
        assertEquals(1, d.getPendingFlag());
        ApprovalRequest back = GwApprovalRequestTranslator.toEntity(d);
        assertEquals(ApprovalType.KEY_ISSUE, back.getType());
        assertEquals(ApprovalStatus.PENDING, back.getStatus());
        assertEquals("ci-bot", back.getPayload().get("name"));
        assertEquals(10, ((Number) back.getPayload().get("qpmLimit")).intValue());
        assertEquals(now, back.getCreatedAt());
    }

    @Test
    void roundTrip_terminalPayloadNullSafe() {
        ApprovalRequest e = new ApprovalRequest();
        e.setType(ApprovalType.QUOTA_INCREASE);
        e.setStatus(ApprovalStatus.REJECTED);
        e.setField("MONTHLY_QUOTA");
        e.setPayload(Map.of("desiredValue", 3000000L, "reason", "新业务"));
        e.setPendingFlag(null);
        e.setRejectReason("暂缓");
        GwApprovalRequestDO d = GwApprovalRequestTranslator.toDo(e);
        assertNull(d.getPendingFlag(), "终态 pending_flag 必须 NULL（部分唯一索引语义）");
        ApprovalRequest back = GwApprovalRequestTranslator.toEntity(d);
        assertEquals(ApprovalStatus.REJECTED, back.getStatus());
        assertEquals("暂缓", back.getRejectReason());
        assertEquals(3000000L, ((Number) back.getPayload().get("desiredValue")).longValue());
    }
}

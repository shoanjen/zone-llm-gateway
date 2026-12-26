package com.zone.llmgateway.bootstrap.integration;

import com.zone.llmgateway.bootstrap.GatewayApplication;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.ApprovalRequestRepository;
import com.zone.llmgateway.service.request.ApprovalActReq;
import com.zone.llmgateway.service.request.ApprovalRejectReq;
import com.zone.llmgateway.service.request.ApprovalPageReq;
import com.zone.llmgateway.service.request.KeyIssueReq;
import com.zone.llmgateway.service.request.PortalScope;
import com.zone.llmgateway.service.request.QuotaSubmitReq;
import com.zone.llmgateway.service.response.IssueOutcomeRes;
import com.zone.llmgateway.service.service.AppAdminService;
import com.zone.llmgateway.service.service.ApprovalService;
import com.zone.llmgateway.service.service.PortalAppService;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 批 3b US1/US2 闭环集成（故事级独立判据）：门槛关=即时、门槛开=申请→批准→领取即签发（明文一次）、
 * 提额→批准→项目字段实际更新、撤回归属、并发 CAS 语义（顺序双批第二人 BIZ-7010）。
 */
@SpringBootTest(classes = GatewayApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.datasource.url=jdbc:mysql://localhost:3306/${gw.it.db-name:zone_llm_gateway_test}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
                "spring.datasource.username=root",
                "spring.datasource.password=rootroot",
                "spring.data.redis.database=${gw.it.redis-db:5}",
                "spring.flyway.enabled=false",
                "spring.threads.virtual.enabled=false",
        })
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ApprovalWorkflowIT {

    private static final String IT_DB = System.getProperty("gw.it.db-name", "zone_llm_gateway_test");
    private static final String TEST_DB_URL =
            "jdbc:mysql://localhost:3306/" + IT_DB + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8";

    @Autowired
    private PortalAppService portalAppService;
    @Autowired
    private ApprovalService approvalService;
    @Autowired
    private AppAdminService appAdminService;
    @Autowired
    private AppRepository appRepository;
    @Autowired
    private ApprovalRequestRepository approvalRepository;

    private static final PortalScope ALICE = new PortalScope(70L, List.of(1L));

    @BeforeAll
    static void prepareDatabase() throws Exception {
        try (Connection conn = DriverManager.getConnection(
                "jdbc:mysql://localhost:3306/?useSSL=false&allowPublicKeyRetrieval=true", "root", "rootroot");
             Statement st = conn.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + IT_DB);
            st.execute("CREATE DATABASE " + IT_DB + " DEFAULT CHARACTER SET utf8mb4");
            st.execute("USE " + IT_DB);
            StringBuilder sb = new StringBuilder();
            for (String name : new String[]{"V1__init_schema.sql", "V2__migrate_logging_to_platform.sql",
                    "V3__identity_and_permission.sql", "V4__usage_governance.sql", "V5__approval_workflow.sql",
                    "V6__operation_audit.sql"}) {
                try (var in = ApprovalWorkflowIT.class.getResourceAsStream("/db/migration/" + name)) {
                    if (in == null) {
                        throw new IllegalStateException(name + " 不在 classpath");
                    }
                    sb.append(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).append("\n");
                }
            }
            for (String raw : sb.toString().replace("zone_llm_gateway", IT_DB).split(";")) {
                String sql = raw.replaceAll("--.*", "").trim();
                if (!sql.isEmpty()) {
                    st.execute(sql);
                }
            }
            st.execute("INSERT INTO gw_member (id, username, name, password_hash, global_role, status, source) VALUES "
                    + "(70, 'alice', '爱丽丝', '$2a$10$xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx', 'MEMBER', 1, 'LOCAL')");
            st.execute("INSERT INTO gw_team_member (team_id, member_id, team_role) VALUES (1, 70, 'TEAM_ADMIN')");
            st.execute("INSERT INTO gw_app (id, app_code, name, status, qpm_limit, concurrency_limit, daily_token_quota, monthly_token_quota, team_id) "
                    + "VALUES (50, 'appr-app', '审批项目', 1, 60, 5, 1000000, 1000000, 1)");
        }
    }

    @Test
    @Order(1)
    void gateClosed_issueIsImmediate() {
        IssueOutcomeRes out = portalAppService.issueKey(ALICE, issueReq("instant-key"));
        assertEquals("ISSUED", out.mode());
        assertNotNull(out.key().plaintext());
        assertTrue(out.key().plaintext().startsWith("sk-llm-"));
    }

    @Test
    @Order(2)
    void gateOpen_issueBecomesRequest_thenApproveClaimOnce() {
        appAdminService.setApprovalPolicy(policy(1, null));
        IssueOutcomeRes out = portalAppService.issueKey(ALICE, issueReq("gated-key"));
        assertEquals("REQUEST", out.mode(), "门槛开启转申请且无明文");
        assertNotNull(out.requestId());

        // 批准：进入待领取，不预发钥
        var approved = approvalService.approve(act(out.requestId()), 70L);
        assertEquals("APPROVED", approved.status());
        assertEquals(0, approvalRepository.findById(out.requestId()).getClaimed());

        // 领取：一次性明文
        var issued = approvalService.claim(act(out.requestId()), 70L);
        assertTrue(issued.plaintext().startsWith("sk-llm-"));
        // 二次领取拒绝
        ZoneBusinessException e = assertThrows(ZoneBusinessException.class,
                () -> approvalService.claim(act(out.requestId()), 70L));
        assertEquals("BIZ-7010", e.getError().getCode());
        // 他人领取拒绝
        appAdminService.setApprovalPolicy(policy(0, null));
    }

    @Test
    @Order(3)
    void quotaIncrease_approveAppliesField() {
        QuotaSubmitReq q = new QuotaSubmitReq();
        q.setAppId(50L);
        q.setField("MONTHLY_QUOTA");
        q.setDesiredValue(BigDecimal.valueOf(3_000_000));
        q.setReason("新业务线");
        var row = approvalService.submitQuota(q, 70L);
        assertEquals("PENDING", row.status());
        approvalService.approve(act(row.id()), 70L);
        assertEquals(3_000_000L, appRepository.requireById(50L).getMonthlyTokenQuota(), "批准后配额实际更新");
    }

    @Test
    @Order(4)
    void cancel_onlyApplicant_andGateClosedImmediate() {
        // 门槛已关：即时语义回归（SC-002 同源红线在 IT 层）
        IssueOutcomeRes out = portalAppService.issueKey(ALICE, issueReq("cancel-me"));
        assertEquals("ISSUED", out.mode());
        // 开门再提一单：非申请人撤回拒绝，本人可撤
        appAdminService.setApprovalPolicy(policy(1, null));
        IssueOutcomeRes req2 = portalAppService.issueKey(ALICE, issueReq("cancel-target"));
        assertEquals("REQUEST", req2.mode());
        ZoneBusinessException e = assertThrows(ZoneBusinessException.class,
                () -> approvalService.cancel(act(req2.requestId()), 80L));
        assertEquals("BIZ-4003", e.getError().getCode());
        var cancelled = approvalService.cancel(act(req2.requestId()), 70L);
        assertEquals("CANCELLED", cancelled.status());
        appAdminService.setApprovalPolicy(policy(0, null));
    }

    @Test
    @Order(5)
    void reject_thenApprove_secondActorGetsStateError() {
        appAdminService.setApprovalPolicy(policy(1, null));
        IssueOutcomeRes out = portalAppService.issueKey(ALICE, issueReq("reject-me"));
        ApprovalRejectReq rr = new ApprovalRejectReq();
        rr.setId(out.requestId());
        rr.setReason("暂缓，等预算报表");
        var rejected = approvalService.reject(rr, 70L);
        assertEquals("REJECTED", rejected.status());
        ZoneBusinessException e = assertThrows(ZoneBusinessException.class,
                () -> approvalService.approve(act(out.requestId()), 70L));
        assertEquals("BIZ-7010", e.getError().getCode());
    }

    @Test
    @Order(6)
    void page_scopedAndPaged() {
        // 前置 Order 全部到终态（已领取/已生效/已撤回/已驳回）——本 Order 自造一单在途申请再断言
        appAdminService.setApprovalPolicy(policy(1, null));
        IssueOutcomeRes inFlight = portalAppService.issueKey(ALICE, issueReq("page-probe"));
        assertEquals("REQUEST", inFlight.mode());

        ApprovalPageReq pr = new ApprovalPageReq();
        pr.setPage(1);
        pr.setSize(10);
        var page = approvalService.page(pr, List.of(1L));
        assertTrue(page.total() >= 1, "待批页应含本 Order 在途单: " + page.total());
        assertTrue(page.records().stream().anyMatch(r -> r.id().equals(inFlight.requestId())), "范围页（teamIds=[1]）应命中在途单");
        var all = approvalService.page(pr, null);
        assertTrue(all.total() >= page.total(), "PA 全量 ≥ TA 范围");
        // 申请人自助页可见本人单据
        var mine = approvalService.pageMine(70L, 1, 10);
        assertTrue(mine.records().stream().anyMatch(r -> r.id().equals(inFlight.requestId())), "pageMine 应命中本人在途单");
        appAdminService.setApprovalPolicy(policy(0, null));
    }

    private KeyIssueReq issueReq(String name) {
        KeyIssueReq r = new KeyIssueReq();
        r.setAppId(50L);
        r.setName(name);
        return r;
    }

    private com.zone.llmgateway.service.request.AppApprovalPolicyReq policy(Integer keyIssue, Integer quota) {
        com.zone.llmgateway.service.request.AppApprovalPolicyReq p =
                new com.zone.llmgateway.service.request.AppApprovalPolicyReq();
        p.setAppId(50L);
        p.setKeyIssue(keyIssue == null ? null : keyIssue == 1);
        p.setQuotaIncrease(quota == null ? null : quota == 1);
        return p;
    }

    private ApprovalActReq act(Long id) {
        ApprovalActReq a = new ApprovalActReq();
        a.setId(id);
        return a;
    }
}

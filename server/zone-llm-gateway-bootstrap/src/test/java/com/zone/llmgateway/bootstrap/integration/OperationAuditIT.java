package com.zone.llmgateway.bootstrap.integration;

import com.zone.llmgateway.bootstrap.GatewayApplication;
import com.zone.llmgateway.service.request.AppPageReq;
import com.zone.llmgateway.service.request.AppUpsertReq;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.KeyIssueReq;
import com.zone.llmgateway.service.response.AppRes;
import com.zone.llmgateway.service.response.IssueOutcomeRes;
import com.zone.llmgateway.service.service.AppAdminService;
import com.zone.llmgateway.web.audit.AuditAspect;
import com.zone.llmgateway.web.controller.AppController;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 批 4 US1（T012）：管理写操作真库台账——切面（AspectJProxyFactory 真织入 AppController）+
 * AuditRecorder（flush-interval-ms=50 快微批）+ gw_admin_audit 真表：
 * create/update 各一成功、delete 一失败（FAIL 带码）、签发响应明文不落库（summary 全表扫零命中）。
 * 绕开签名链直调代理（织入路径真实性由 AspectJ 保证；HTTP 面=浏览器走查与 e2e 第 13 段）。
 */
@SpringBootTest(classes = GatewayApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.datasource.url=jdbc:mysql://localhost:3306/${gw.it.db-name:zone_llm_gateway_test}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
                "spring.datasource.username=root",
                "spring.datasource.password=rootroot",
                "spring.data.redis.database=${gw.it.redis-db:5}",
                "spring.flyway.enabled=false",
                "spring.threads.virtual.enabled=false",
                "llm-gateway.audit.flush-interval-ms=50",
        })
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class OperationAuditIT {

    private static final String IT_DB = System.getProperty("gw.it.db-name", "zone_llm_gateway_test");
    private static final String TEST_DB_URL =
            "jdbc:mysql://localhost:3306/" + IT_DB + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8";

    @Autowired
    private AuditAspect auditAspect;
    @Autowired
    private AppController appController;
    @Autowired
    private AppAdminService appAdminService;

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
                try (var in = OperationAuditIT.class.getResourceAsStream("/db/migration/" + name)) {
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
        }
    }

    /** Spring 自动代理已将 AuditAspect 织入 appController（本 IT 早期双层包裹实证双录后移除手工包裹）。 */
    private AppController wovenController() {
        return appController;
    }

    /** 等待审计行落库（微批 50ms 异步）：至多 3s 轮询，条件满足即返回当前计数。 */
    private long awaitCount(String where, long expectAtLeast) throws Exception {
        long n = -1;
        for (int i = 0; i < 60; i++) {
            n = count(where);
            if (n >= expectAtLeast) {
                return n;
            }
            Thread.sleep(50);
        }
        return n;
    }

    private long count(String where) throws Exception {
        try (Connection conn = DriverManager.getConnection(TEST_DB_URL, "root", "rootroot");
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT COUNT(*) FROM gw_admin_audit" + (where == null ? "" : " WHERE " + where))) {
            ResultSet rs = ps.executeQuery();
            rs.next();
            return rs.getLong(1);
        }
    }

    @Test
    @Order(1)
    void createApp_success_recorded() throws Exception {
        AppUpsertReq req = new AppUpsertReq();
        req.setAppCode("audit-it");
        req.setName("审计集成应用");
        req.setQpmLimit(60);
        AppRes res = wovenController().create(req).getData();
        assertNotNull(res.id());
        assertEquals(1, awaitCount("result='OK' AND action='create_app' AND resource_id='" + res.id() + "'", 1));
    }

    @Test
    @Order(2)
    void updateApp_success_recorded() throws Exception {
        AppPageReq pageReq = new AppPageReq();
        pageReq.setPage(1);
        pageReq.setSize(10);
        Long appId = appAdminService.page(pageReq).records().get(0).id();
        AppUpsertReq req = new AppUpsertReq();
        req.setId(appId);
        req.setName("审计集成应用-改名");
        wovenController().update(req);
        assertTrue(awaitCount("result='OK' AND action='update_app' AND resource_id='" + appId + "'", 1) >= 1);
    }

    @Test
    @Order(3)
    void deleteApp_failRecordedWithCode() throws Exception {
        AppPageReq pageReq = new AppPageReq();
        pageReq.setPage(1);
        pageReq.setSize(10);
        Long appId = appAdminService.page(pageReq).records().get(0).id();
        IdReq delReq = new IdReq();
        delReq.setId(appId);
        wovenController().delete(delReq).getData();   // 第一次：成功删
        try {
            wovenController().delete(delReq).getData();   // 第二次：必然 BIZ-4004（已不存在）
        } catch (ZoneBusinessException expected) {
            // 失败亦录（FR-005）：业务失败继续断言
        }
        assertTrue(awaitCount("result='FAIL' AND action='delete_app' AND code IS NOT NULL", 1) >= 1,
                "失败审计行须带失败码");
    }

    @Test
    @Order(4)
    void issueKey_plaintext_neverLandedInSummary() throws Exception {
        AppPageReq pageReq = new AppPageReq();
        pageReq.setPage(1);
        pageReq.setSize(10);
        Long appId = appAdminService.page(pageReq).records().get(0).id();
        KeyIssueReq req = new KeyIssueReq();
        req.setAppId(appId);
        req.setName("audit-plaintext-probe");
        IssueOutcomeRes out = wovenController().issueKey(req).getData();
        String plaintext = out.key().plaintext();
        assertNotNull(plaintext);
        awaitCount("action='issue_key'", 1);
        try (Connection conn = DriverManager.getConnection(TEST_DB_URL, "root", "rootroot");
             PreparedStatement ps = conn.prepareStatement("SELECT summary FROM gw_admin_audit WHERE summary IS NOT NULL")) {
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                String summary = rs.getString(1);
                assertTrue(!summary.contains(plaintext), "签发明文不得落入审计摘要");
                assertTrue(!summary.contains("$2a$"), "bcrypt 形态不得出现");
            }
        }
    }

    @Test
    @Order(5)
    void allRows_haveCompleteFacets() throws Exception {
        awaitCount("action='issue_key'", 1);
        try (Connection conn = DriverManager.getConnection(TEST_DB_URL, "root", "rootroot");
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT actor_name, actor_kind, action, resource_type, result FROM gw_admin_audit");
             ResultSet rs = ps.executeQuery()) {
            int rows = 0;
            while (rs.next()) {
                rows++;
                assertNotNull(rs.getString(1), "actor_name 必填");
                assertNotNull(rs.getString(2), "actor_kind 必填");
                assertNotNull(rs.getString(3), "action 必填");
                assertNotNull(rs.getString(4), "resource_type 必填");
                assertNotNull(rs.getString(5), "result 必填");
            }
            assertTrue(rows >= 4, "至少覆盖 create/update/delete/issue 四动作，实际 " + rows);
        }
    }
}

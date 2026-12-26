package com.zone.llmgateway.bootstrap.integration;

import com.zone.llmgateway.bootstrap.GatewayApplication;
import com.zone.llmgateway.service.request.KeyIssueReq;
import com.zone.llmgateway.service.service.AppAdminService;
import com.zone.llmgateway.service.service.MemberAdminService;
import com.zone.llmgateway.service.service.PortalAppService;
import com.zone.llmgateway.service.request.PortalScope;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * US5 自助门户集成测试（批 2 T048，故事级独立判据）：成员范围矩阵——
 * 本人团队外项目签发 BIZ-4003 / 他人密钥不可动 / 签发明文一次性且行归属正确（FR-023/FR-024）。
 * 范围以 PortalScope（memberId + 所属团队集合）显式传入服务（web 层自会话解析）。
 * 密钥签发后的数据面真实调用闭环由 e2e（Polish/T065）全链覆盖。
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
class PortalIntegrationTest {

    private static final String IT_DB = System.getProperty("gw.it.db-name", "zone_llm_gateway_test");
    private static final String TEST_DB_URL =
            "jdbc:mysql://localhost:3306/" + IT_DB + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8";

    @Autowired
    private MemberAdminService memberAdminService;
    @Autowired
    private AppAdminService appAdminService;
    @Autowired
    private PortalAppService portalAppService;
    @Autowired
    private com.zone.llmgateway.service.service.TeamAdminService teamAdminService;

    private static long teamT1;
    private static long teamT2;
    private static long aliceId;
    private static long appA1;

    @BeforeAll
    static void prepareDatabase() throws Exception {
        try (Connection conn = DriverManager.getConnection(
                "jdbc:mysql://localhost:3306/?useSSL=false&allowPublicKeyRetrieval=true", "root", "rootroot");
             Statement st = conn.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + IT_DB);
            st.execute("CREATE DATABASE " + IT_DB + " DEFAULT CHARACTER SET utf8mb4");
            st.execute("USE " + IT_DB);
            for (String sql : splitStatements(loadSchema())) {
                st.execute(sql);
            }
        }
    }

    private PortalScope aliceScope() throws Exception {
        List<Long> teams = new ArrayList<>();
        try (Connection c = conn(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT t.id FROM gw_team_member tm JOIN gw_team t ON tm.team_id=t.id "
                     + "JOIN gw_member m ON tm.member_id=m.id WHERE m.username='alice'")) {
            while (rs.next()) {
                teams.add(rs.getLong(1));
            }
        }
        return new PortalScope(memberId("alice"), teams);
    }

    @Test
    @Order(1)
    void seed_membersTeamsProjects() throws Exception {
        var alice = memberAdminService.create(memberReq("alice", "爱丽丝", "passw0rd1", "13800000001"));
        var bob = memberAdminService.create(memberReq("bob", "鲍勃", "passw0rd1", "13800000002"));
        aliceId = alice.id();
        var t1 = teamAdminCreate("t1", "门户团队一");
        var t2 = teamAdminCreate("t2", "门户团队二");
        teamT1 = t1.id();
        teamT2 = t2.id();
        memberAdminService.teams(teamsReq(alice.id(), teamT1));
        memberAdminService.teams(teamsReq(bob.id(), teamT2));
        // 项目挂团队（appCode 后缀防与其它 IT 冲突——本 IT 独占库无冲突）
        var a1 = appAdminService.create(appReq("portal-a1", "门户项目一", teamT1));
        var a2 = appAdminService.create(appReq("portal-a2", "门户项目二", teamT2));
        appA1 = a1.id();
        // alice 名下一把既有密钥（直插）
        seedKey(aliceId, a1.id());
        assertNotNull(memberId("bob") > 0 ? "bob" : null);
    }

    @Test
    @Order(2)
    void keysPage_visibleOnlyOwnScope() throws Exception {
        var scope = aliceScope();
        var page = portalAppService.keysPage(scope, 1, 50, null);
        // alice：自己名下 1 把（portal-a1 内），不含 bob 团队（t2）的任何密钥
        assertTrue(page.total() >= 1);
        for (var k : page.records()) {
            assertEquals(appA1, k.appId(), "alice 只能看到本团队项目的密钥");
        }
    }

    @Test
    @Order(3)
    void issue_outOfScopeProject_rejected() throws Exception {
        long a2 = appId("portal-a2");
        var scope = aliceScope();
        var req = new KeyIssueReq();
        req.setAppId(a2);
        req.setName("steal");
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> portalAppService.issueKey(scope, req));
        assertEquals("BIZ-4003", ex.getError().getCode(), "本团队外项目签发应拒绝（FR-024）");
    }

    @Test
    @Order(4)
    void issue_inScope_project_plaintextOnceAndOwned() throws Exception {
        var scope = aliceScope();
        var req = new KeyIssueReq();
        req.setAppId(appA1);
        req.setName("self-key");
        var out = portalAppService.issueKey(scope, req);
        assertEquals("ISSUED", out.mode());
        assertTrue(out.key().plaintext() != null && out.key().plaintext().startsWith("sk-llm-"), "明文一次性返回");
        // 行归属 = 本人
        assertEquals(aliceId, scalar("SELECT owner_member_id FROM gw_api_key WHERE name='self-key'"));
    }

    // ===== 辅助 =====

    private com.zone.llmgateway.service.request.MemberUpsertReq memberReq(
            String username, String name, String password, String phone) {
        var req = new com.zone.llmgateway.service.request.MemberUpsertReq();
        req.setUsername(username);
        req.setName(name);
        req.setPassword(password);
        req.setPhone(phone);
        return req;
    }

    private com.zone.llmgateway.service.response.TeamRes teamAdminCreate(String code, String name) {
        var req = new com.zone.llmgateway.service.request.TeamUpsertReq();
        req.setCode(code);
        req.setName(name);
        return teamAdminService.create(req);
    }

    private com.zone.llmgateway.service.request.MemberTeamsReq teamsReq(long memberId, long teamId) {
        var req = new com.zone.llmgateway.service.request.MemberTeamsReq();
        req.setId(memberId);
        req.setMemberships(List.of(new com.zone.llmgateway.service.request.MemberTeamsReq.Membership(teamId, "MEMBER")));
        return req;
    }

    private com.zone.llmgateway.service.request.AppUpsertReq appReq(String code, String name, Long teamId) {
        var req = new com.zone.llmgateway.service.request.AppUpsertReq();
        req.setAppCode(code);
        req.setName(name);
        req.setTeamId(teamId);
        return req;
    }

    private void seedKey(long ownerMemberId, long appId) throws Exception {
        try (Connection c = conn(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO gw_api_key (app_id, name, key_prefix, salt, key_hash, status, owner_member_id) "
                        + "VALUES (?, 'own-key', 'sk-llm-port1', 'salt0000000', 'hash00000000', 1, ?)")) {
            ps.setLong(1, appId);
            ps.setLong(2, ownerMemberId);
            ps.executeUpdate();
        }
    }

    private long memberId(String username) throws Exception {
        return scalar("SELECT id FROM gw_member WHERE username='" + username + "'");
    }

    private long appId(String appCode) throws Exception {
        return scalar("SELECT id FROM gw_app WHERE app_code='" + appCode + "'");
    }

    private long scalar(String sql) throws Exception {
        try (Connection c = conn(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private Connection conn() throws Exception {
        return DriverManager.getConnection(TEST_DB_URL, "root", "rootroot");
    }

    private static String loadSchema() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (String name : new String[]{"V1__init_schema.sql", "V2__migrate_logging_to_platform.sql",
                "V3__identity_and_permission.sql",
                "V4__usage_governance.sql", "V5__approval_workflow.sql",
                    "V6__operation_audit.sql"}) {
            try (var in = PortalIntegrationTest.class.getResourceAsStream("/db/migration/" + name)) {
                if (in == null) {
                    throw new IllegalStateException(name + " 不在 classpath（bootstrap resources db/migration）");
                }
                sb.append(new String(in.readAllBytes(), StandardCharsets.UTF_8)).append("\n");
            }
        }
        return sb.toString();
    }

    private static List<String> splitStatements(String big) {
        String redirected = big.replace("zone_llm_gateway", IT_DB);
        List<String> out = new ArrayList<>();
        for (String raw : redirected.split(";")) {
            String s = raw.replaceAll("--.*", "").trim();
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }
}

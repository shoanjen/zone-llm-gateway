package com.zone.llmgateway.bootstrap.integration;

import com.zone.llmgateway.bootstrap.GatewayApplication;
import com.zone.llmgateway.service.request.MemberStatusReq;
import com.zone.llmgateway.service.request.MemberTeamsReq;
import com.zone.llmgateway.service.request.MemberUpsertReq;
import com.zone.llmgateway.service.request.TransferKeysReq;
import com.zone.llmgateway.service.service.MemberAdminService;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * US2 成员名册生命周期集成测试（批 2 T025，故事级独立判据）：
 * 入册→签发→停用（密钥行级联停用+团队保留）→启用不恢复密钥→移交→最后平台管理员守卫 BIZ-7005
 * →手机号唯一 BIZ-4005（FR-007~FR-011/SC-003）。库为本 IT 独占重建（V1+V2+V3）。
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
class MemberLifecycleIntegrationTest {

    private static final String IT_DB = System.getProperty("gw.it.db-name", "zone_llm_gateway_test");
    private static final String TEST_DB_URL =
            "jdbc:mysql://localhost:3306/" + IT_DB + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8";

    @Autowired
    private MemberAdminService memberAdminService;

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

    @Test
    @Order(1)
    void enroll_aliceAndBob_andSuperAdmin() throws Exception {
        MemberUpsertReq alice = upsert("alice", "爱丽丝", "passw0rd1", "13800000001", "alice@corp.dev", null);
        var a = memberAdminService.create(alice);
        assertTrue(a.id() > 0);
        MemberUpsertReq bob = upsert("bob", "鲍勃", "passw0rd1", "13800000002", null, null);
        assertTrue(memberAdminService.create(bob).id() > 0);
        MemberUpsertReq root = upsert("root", "超管", "passw0rd1", null, "root@corp.dev", "PLATFORM_ADMIN");
        assertTrue(memberAdminService.create(root).id() > 0);
        // alice 并入默认团队
        MemberTeamsReq teams = new MemberTeamsReq();
        teams.setId(a.id());
        teams.setMemberships(List.of(new MemberTeamsReq.Membership(defaultTeamId(), "MEMBER")));
        memberAdminService.teams(teams);
        assertEquals(1, count("SELECT COUNT(*) FROM gw_team_member tm "
                + "JOIN gw_member m ON tm.member_id=m.id JOIN gw_team t ON tm.team_id=t.id "
                + "WHERE m.username='alice' AND t.code='default'"), "alice 应在默认团队");
    }

    @Test
    @Order(2)
    void disable_alice_cascadesKeysInDb_enableDoesNotRestore() throws Exception {
        long aliceId = memberId("alice");
        seedKey(aliceId, "sk-llm-alice-key");
        memberAdminService.status(new MemberStatusReq(aliceId, 0));
        assertEquals(0, count("SELECT status FROM gw_api_key WHERE key_prefix='sk-llm-alice-key'"),
                "停用成员应级联停用其密钥（FR-008）");
        assertEquals(0, count("SELECT status FROM gw_member WHERE username='alice'"));
        // 启用不自动恢复密钥
        memberAdminService.status(new MemberStatusReq(aliceId, 1));
        assertEquals(1, count("SELECT status FROM gw_member WHERE username='alice'"));
        assertEquals(0, count("SELECT status FROM gw_api_key WHERE key_prefix='sk-llm-alice-key'"),
                "启用成员不恢复密钥（FR-008）");
    }

    @Test
    @Order(3)
    void transferKeys_aliceToBob() throws Exception {
        long aliceId = memberId("alice");
        long bobId = memberId("bob");
        var res = memberAdminService.transferKeys(new TransferKeysReq(aliceId, bobId));
        assertEquals(1, res.transferred());
        assertEquals(bobId, scalar("SELECT owner_member_id FROM gw_api_key WHERE key_prefix='sk-llm-alice-key'"));
    }

    @Test
    @Order(4)
    void lastPlatformAdmin_guard() throws Exception {
        long rootId = memberId("root");
        var req = new MemberStatusReq(rootId, 0);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> memberAdminService.status(req));
        assertEquals("BIZ-7005", ex.getError().getCode());
    }

    @Test
    @Order(5)
    void phoneUnique_guard() throws Exception {
        MemberUpsertReq dup = upsert("carol", "卡萝", "passw0rd1", "13800000001", null, null);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class, () -> memberAdminService.create(dup));
        assertEquals("BIZ-4005", ex.getError().getCode());
    }

    // ===== 辅助 =====

    private MemberUpsertReq upsert(String username, String name, String password, String phone, String email, String role) {
        MemberUpsertReq req = new MemberUpsertReq();
        req.setUsername(username);
        req.setName(name);
        req.setPassword(password);
        req.setPhone(phone);
        req.setEmail(email);
        req.setGlobalRole(role);
        return req;
    }

    private long memberId(String username) throws Exception {
        return scalar("SELECT id FROM gw_member WHERE username='" + username + "'");
    }

    private long defaultTeamId() throws Exception {
        return scalar("SELECT id FROM gw_team WHERE code='default'");
    }

    private void seedKey(long ownerMemberId, String keyPrefix) throws Exception {
        try (Connection c = conn(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO gw_api_key (app_id, name, owner, key_prefix, salt, key_hash, status, owner_member_id) "
                        + "VALUES (1, 'lifecycle-key', ?, ?, ?, ?, 1, ?)")) {
            ps.setString(1, "alice");
            ps.setString(2, keyPrefix);
            ps.setString(3, "salt00000000");
            ps.setString(4, "hash00000000");
            ps.setLong(5, ownerMemberId);
            ps.executeUpdate();
        }
    }

    private int count(String sql) throws Exception {
        return (int) scalar(sql);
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
            try (var in = MemberLifecycleIntegrationTest.class.getResourceAsStream("/db/migration/" + name)) {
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

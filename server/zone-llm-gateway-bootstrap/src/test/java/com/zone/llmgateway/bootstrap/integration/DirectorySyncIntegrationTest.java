package com.zone.llmgateway.bootstrap.integration;

import com.zone.llmgateway.bootstrap.GatewayApplication;
import com.zone.llmgateway.domain.gateway.IdentityAuthProvider;
import com.zone.llmgateway.infrastructure.identity.FeishuDirectoryClient;
import com.zone.llmgateway.service.response.SyncRunRes;
import com.zone.llmgateway.service.service.DirectorySyncService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * US6 通讯录同步集成测试（批 2 T056，故事级独立判据）：stub 通讯录（2 部门 3 人）一次同步生成
 * 团队/成员/登录身份/团队归属；移除一人再同步 → 停用 + 密钥级联停用 + 报告计数正确；
 * 本地成员不动；provider 异常 → FAILED 且数据不变（spec US6 验收场景）。
 * FeishuDirectoryClient 以 MockitoBean 原位替换（同 source 键，无重复装配）。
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
class DirectorySyncIntegrationTest {

    private static final String IT_DB = System.getProperty("gw.it.db-name", "zone_llm_gateway_test");
    private static final String TEST_DB_URL =
            "jdbc:mysql://localhost:3306/" + IT_DB + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8";

    @Autowired
    private DirectorySyncService directorySyncService;

    @MockitoBean
    private FeishuDirectoryClient feishuClient;

    /** 可变通讯录：第一轮 2 部门 3 人；第二轮移除 bob。 */
    private static final AtomicReference<List<IdentityAuthProvider.DirectoryDept>> DEPTS = new AtomicReference<>();
    private static final AtomicReference<List<IdentityAuthProvider.DirectoryUser>> USERS = new AtomicReference<>();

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
            // FEISHU 身份源行（enabled；cipher 任意串——provider 已 mock 不触凭据）
            st.execute("INSERT INTO gw_identity_source (type, enabled, credential_cipher, sync_interval_minutes) "
                    + "VALUES ('FEISHU', 1, 'stub-cipher', 30)");
            // 本地成员（不应被同步触碰）
            st.execute("INSERT INTO gw_member (username, name, global_role, status, source, password_hash) "
                    + "VALUES ('localguy', '本地成员', 'MEMBER', 1, 'LOCAL', 'x')");
        }
        DEPTS.set(List.of(
                new IdentityAuthProvider.DirectoryDept("d1", "平台部", null),
                new IdentityAuthProvider.DirectoryDept("d2", "数据部", null)));
        USERS.set(List.of(
                new IdentityAuthProvider.DirectoryUser("u_alice", "un_a", "13800000001", "alice@corp.dev", "爱丽丝", List.of("d1")),
                new IdentityAuthProvider.DirectoryUser("u_bob", "un_b", "13800000002", "bob@corp.dev", "鲍勃", List.of("d1", "d2")),
                new IdentityAuthProvider.DirectoryUser("u_carol", "un_c", null, null, "卡罗尔", List.of("d2"))));
    }

    private void stubProvider() {
        when(feishuClient.source()).thenReturn("FEISHU");
        org.mockito.Mockito.doNothing().when(feishuClient).ping();
        when(feishuClient.listDepartments()).thenAnswer(inv -> DEPTS.get());
        when(feishuClient.listUsers(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(inv -> USERS.get().stream()
                        .filter(u -> u.deptExternalIds().contains(inv.getArgument(0)))
                        .toList());
    }

    @Test
    @Order(1)
    void firstSync_createsTeamsMembersIdentitiesAndMemberships() {
        stubProvider();
        SyncRunRes res = directorySyncService.sync("FEISHU", true);
        assertEquals("OK", res.status(), "首轮同步应成功");
        assertEquals(2, res.deptAdded(), "2 个部门 → 2 个团队");
        assertEquals(3, res.memberAdded(), "3 名通讯录成员建档");
        assertEquals(0, res.memberDisabled());
        // 团队落库
        assertEquals(2, scalar("SELECT COUNT(*) FROM gw_team WHERE source='FEISHU'"));
        // SYNC 成员 + 登录身份
        assertEquals(3, scalar("SELECT COUNT(*) FROM gw_member WHERE source='SYNC'"));
        assertEquals(3, scalar("SELECT COUNT(*) FROM gw_login_identity WHERE source='FEISHU'"));
        // bob 一人多部门 → 2 条归属
        assertEquals(2, scalar("SELECT COUNT(*) tm FROM gw_team_member tm JOIN gw_member m ON tm.member_id=m.id "
                + "WHERE m.username='feishu_u_bob'"));
    }

    @Test
    @Order(2)
    void secondSync_departedMemberDisabledWithKeysCascaded() throws Exception {
        stubProvider();
        // bob 名下 2 把密钥（直插）
        long bobId = scalar("SELECT id FROM gw_member WHERE username='feishu_u_bob'");
        seedKey(bobId);
        seedKey(bobId);
        // 通讯录移除 bob
        USERS.set(USERS.get().stream().filter(u -> !"u_bob".equals(u.externalId())).toList());
        SyncRunRes res = directorySyncService.sync("FEISHU", true);
        assertEquals("OK", res.status());
        assertEquals(1, res.memberDisabled(), "bob 离职 → 停用");
        assertEquals(2, res.keysDisabled(), "bob 两把密钥级联停用");
        assertEquals(0, scalar("SELECT status FROM gw_member WHERE username='feishu_u_bob'"), "成员已停用");
        assertEquals(0, scalar("SELECT COUNT(*) FROM gw_api_key WHERE owner_member_id=" + bobId + " AND status=1"),
                "bob 密钥全部停用");
    }

    @Test
    @Order(3)
    void localMemberUntouched() {
        stubProvider();
        directorySyncService.sync("FEISHU", true);
        assertEquals(1, scalar("SELECT status FROM gw_member WHERE username='localguy'"), "本地成员不受同步影响");
    }

    @Test
    @Order(4)
    void providerFailure_reportedFailedAndDataUntouched() {
        when(feishuClient.source()).thenReturn("FEISHU");
        org.mockito.Mockito.doThrow(new IllegalStateException("网络不可达")).when(feishuClient).ping();
        long teamsBefore = scalar("SELECT COUNT(*) FROM gw_team");
        long membersBefore = scalar("SELECT COUNT(*) FROM gw_member");
        SyncRunRes res = directorySyncService.sync("FEISHU", true);
        assertEquals("FAILED", res.status(), "provider 异常 → 报告 FAILED");
        assertEquals(teamsBefore, scalar("SELECT COUNT(*) FROM gw_team"), "团队数据不变");
        assertEquals(membersBefore, scalar("SELECT COUNT(*) FROM gw_member"), "成员数据不变");
        // 失败报告落库可审计
        assertEquals(1, scalar("SELECT COUNT(*) FROM gw_sync_run WHERE status='FAILED'"));
    }

    // ===== 辅助 =====

    private static long keySeq = 0;

    private void seedKey(long ownerMemberId) throws Exception {
        try (Connection c = conn(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO gw_api_key (app_id, name, key_prefix, salt, key_hash, status, owner_member_id) "
                        + "VALUES (0, 'dep-key', 'sk-llm-sync', 'salt0000000', ?, 1, ?)")) {
            ps.setString(1, "hashsync" + (keySeq++));
            ps.setLong(2, ownerMemberId);
            ps.executeUpdate();
        }
    }

    private long scalar(String sql) {
        try (Connection c = conn(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        } catch (Exception e) {
            throw new IllegalStateException(e);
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
            try (var in = DirectorySyncIntegrationTest.class.getResourceAsStream("/db/migration/" + name)) {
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

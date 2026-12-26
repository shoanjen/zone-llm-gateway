package com.zone.llmgateway.bootstrap.integration;

import com.zone.llmgateway.bootstrap.GatewayApplication;
import com.zone.llmgateway.domain.gateway.IdentityAuthProvider;
import com.zone.llmgateway.infrastructure.identity.FeishuDirectoryClient;
import com.zone.llmgateway.service.request.OAuthLoginCmd;
import com.zone.llmgateway.service.response.LoginRes;
import com.zone.llmgateway.service.service.AdminAuthAppService;
import com.zone.llmgateway.service.service.MemberAdminService;
import com.zone.middleware.common.exception.ZoneBusinessException;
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
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * US7 账号合并集成测试（批 2 T062，故事级独立判据）：外部登录三链——唯一命中自动绑定（FR-032）/
 * 零命中建档/多命中 BIZ-7006 拒绝静默合并（FR-034）；既有绑定重登命中不重复建档；解绑后重登重走裁决。
 * FeishuDirectoryClient 以 MockitoBean 原位替换，exchangeIdentity 由可变 ExternalIdentity 驱动。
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
class OAuthMergeIntegrationTest {

    private static final String IT_DB = System.getProperty("gw.it.db-name", "zone_llm_gateway_test");
    private static final String TEST_DB_URL =
            "jdbc:mysql://localhost:3306/" + IT_DB + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8";

    @Autowired
    private AdminAuthAppService adminAuthAppService;
    @Autowired
    private MemberAdminService memberAdminService;

    @MockitoBean
    private FeishuDirectoryClient feishuClient;

    private static final AtomicReference<IdentityAuthProvider.ExternalIdentity> EXCHANGE = new AtomicReference<>();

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
            st.execute("INSERT INTO gw_identity_source (type, enabled, credential_cipher, sync_interval_minutes) "
                    + "VALUES ('FEISHU', 1, 'stub', 0)");
            // alice：本地号，手机号命中键（无邮箱）
            st.execute("INSERT INTO gw_member (username, name, phone, global_role, status, source, password_hash) "
                    + "VALUES ('alice_local', '爱丽丝', '13900000001', 'MEMBER', 1, 'LOCAL', 'x')");
            // bob：另一本地号，邮箱命中键（用于多命中冲突）
            st.execute("INSERT INTO gw_member (username, name, email, global_role, status, source, password_hash) "
                    + "VALUES ('bob_local', '鲍勃', 'conflict@corp.dev', 'MEMBER', 1, 'LOCAL', 'x')");
        }
    }

    private void stubExchange(String externalId, String phone, String email) {
        when(feishuClient.source()).thenReturn("FEISHU");
        EXCHANGE.set(new IdentityAuthProvider.ExternalIdentity(
                externalId, "un_" + externalId, phone, email, "外部用户" + externalId));
        when(feishuClient.exchangeIdentity(any(), any()))
                .thenAnswer(inv -> EXCHANGE.get());
    }

    @Test
    @Order(1)
    void uniquePhoneHit_autoBindsExistingMember() {
        stubExchange("ou_alice", "13900000001", null);
        LoginRes res = adminAuthAppService.oauthLogin(new OAuthLoginCmd("FEISHU", "code-1", null, "1.1.1.1"));
        assertEquals("alice_local", res.username(), "手机号唯一命中 → 进同一档案（FR-032）");
        // 绑定落库、无新建档
        assertEquals(1, scalar("SELECT COUNT(*) FROM gw_login_identity WHERE source='FEISHU' AND external_id='ou_alice'"));
        assertEquals(0, scalar("SELECT COUNT(*) FROM gw_member WHERE username='feishu_ou_alice'"),
                "命中既有成员不应再建 feishu_ 账号");
    }

    @Test
    @Order(2)
    void existingBinding_relogin_hitsNoDuplicate() {
        stubExchange("ou_alice", "13900000001", null);
        LoginRes res = adminAuthAppService.oauthLogin(new OAuthLoginCmd("FEISHU", "code-2", null, "1.1.1.1"));
        assertEquals("alice_local", res.username(), "已绑定身份重登命中同一档案");
        assertEquals(1, scalar("SELECT COUNT(*) FROM gw_login_identity WHERE external_id='ou_alice'"),
                "重登不新增登录身份行");
    }

    @Test
    @Order(3)
    void zeroHit_createsNewMember() {
        stubExchange("ou_new", "13977770000", "new@corp.dev");
        long membersBefore = scalar("SELECT COUNT(*) FROM gw_member");
        LoginRes res = adminAuthAppService.oauthLogin(new OAuthLoginCmd("FEISHU", "code-3", null, "1.1.1.1"));
        assertEquals("feishu_ou_new", res.username(), "零命中 → 建档并登录");
        assertEquals(membersBefore + 1, scalar("SELECT COUNT(*) FROM gw_member"));
        assertEquals("FEISHU", str("SELECT source FROM gw_member WHERE username='feishu_ou_new'"),
                "OAuth 建档成员来源=平台");
    }

    @Test
    @Order(4)
    void multiHit_rejectedAsMergeConflict() {
        // 新外部身份同时命中 alice(手机) 与 bob(邮箱) → 无法确认同一人
        stubExchange("ou_conflict", "13900000001", "conflict@corp.dev");
        long membersBefore = scalar("SELECT COUNT(*) FROM gw_member");
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> adminAuthAppService.oauthLogin(new OAuthLoginCmd("FEISHU", "code-4", null, "1.1.1.1")));
        assertEquals("BIZ-7006", ex.getError().getCode(), "多命中拒绝静默合并（FR-034）");
        assertEquals(membersBefore, scalar("SELECT COUNT(*) FROM gw_member"), "冲突不建档");
        assertEquals(0, scalar("SELECT COUNT(*) FROM gw_login_identity WHERE external_id='ou_conflict'"));
    }

    @Test
    @Order(5)
    void unbind_removesBinding_soExternalNoLongerResolvesViaIt() throws Exception {
        // 纯外部号（无手机/邮箱命中键）→ 零命中建档 A
        stubExchange("ou_dave", null, null);
        LoginRes first = adminAuthAppService.oauthLogin(new OAuthLoginCmd("FEISHU", "code-5", null, "1.1.1.1"));
        assertEquals("feishu_ou_dave", first.username(), "无命中键 → 零命中建档");
        long memberId = scalar("SELECT id FROM gw_member WHERE username='feishu_ou_dave'");
        long identityId = scalar("SELECT id FROM gw_login_identity WHERE external_id='ou_dave'");
        // 管理员解绑（T023 端点联动）
        memberAdminService.unbindIdentity(memberId, identityId);
        assertEquals(0, scalar("SELECT COUNT(*) FROM gw_login_identity WHERE external_id='ou_dave'"),
                "解绑后该登录身份行消失，外部号不再经绑定命中 A（FR-033）");
        // 重登：findByExternal 落空 + 无命中键 → 尝试再建档，撞 username 唯一键 → 交管理员裁决（7006）
        stubExchange("ou_dave", null, null);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class,
                () -> adminAuthAppService.oauthLogin(new OAuthLoginCmd("FEISHU", "code-6", null, "1.1.1.1")));
        assertEquals("BIZ-7006", ex.getError().getCode(),
                "解绑后无命中键重登不复用旧档案，撞唯一键拒绝静默合并");
    }

    // ===== 辅助 =====

    private long scalar(String sql) {
        try (Connection c = conn(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String str(String sql) {
        try (Connection c = conn(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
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
                "V3__identity_and_permission.sql", "V4__usage_governance.sql", "V5__approval_workflow.sql",
                    "V6__operation_audit.sql"}) {
            try (var in = OAuthMergeIntegrationTest.class.getResourceAsStream("/db/migration/" + name)) {
                if (in == null) {
                    throw new IllegalStateException(name + " 不在 classpath");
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

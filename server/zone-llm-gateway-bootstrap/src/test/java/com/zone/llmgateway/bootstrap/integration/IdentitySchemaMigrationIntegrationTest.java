package com.zone.llmgateway.bootstrap.integration;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * V3 身份与权限迁移集成测试（批 2 T003）：在迁移专用库（IT 库名 + `_mig` 后缀，随 -Dgw.it.db-name 隔离）上
 * 按生产执行语义跑迁移脚本——V1/V2 建基线并播种存量数据（管理员 + 应用），再执行 V3，断言（data-model.md V3 迁移清单）：
 * ① 6 张新表存在；② 默认团队种子；③ gw_app.team_id 回填；④ gw_admin_user 行迁移为 PLATFORM_ADMIN 成员并入默认团队；
 * ⑤ gw_admin_user 表删除；⑥ 全部唯一键就位；⑦ gw_api_key/gw_app 新列存在。
 *
 * <p>与既有 IT 同构：V1 内嵌 `CREATE DATABASE/USE zone_llm_gateway`，脚本须按测试库重定向后手动逐句执行
 * （不能交 Flyway——USE 会劫持连接打进开发库）。V3 为 Flyway 增量迁移，生产由 Flyway 原样执行同一文件。</p>
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class IdentitySchemaMigrationIntegrationTest {

    /** 集成测试隔离机制同 DataPlaneIntegrationTest（-Dgw.it.db-name），迁移库名追加 _mig 后缀再隔离一层。 */
    private static final String IT_DB = System.getProperty("gw.it.db-name", "zone_llm_gateway_test");
    private static final String MIG_DB = IT_DB + "_mig";
    private static final String MYSQL_ROOT = "jdbc:mysql://localhost:3306/";
    private static final String MIG_URL = MYSQL_ROOT + MIG_DB + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8";

    @BeforeAll
    static void prepareFreshMigrationDb() throws Exception {
        try (Connection c = DriverManager.getConnection(MYSQL_ROOT + "?useSSL=false&allowPublicKeyRetrieval=true", "root", "rootroot");
             Statement st = c.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + MIG_DB);
            st.execute("CREATE DATABASE " + MIG_DB + " DEFAULT CHARACTER SET utf8mb4");
        }
    }

    @Test
    @Order(1)
    void v1v2Baseline_seedsLegacyData() throws Exception {
        try (Connection c = conn(); Statement st = c.createStatement()) {
            execMigration(st, "V1__init_schema.sql");
            execMigration(st, "V2__migrate_logging_to_platform.sql");
            // 播种存量数据：1 名管理员 + 2 个应用（V2 时点 gw_app 尚无 team_id、gw_member 尚不存在）
            st.execute("INSERT INTO gw_admin_user (username, password_hash, status) VALUES ('legacyadmin', '$2a$10$legacyhash', 1)");
            st.execute("INSERT INTO gw_app (app_code, name) VALUES ('proj-a', '项目A')");
            st.execute("INSERT INTO gw_app (app_code, name) VALUES ('proj-b', '项目B')");
            assertFalse(tableExists(st, "gw_member"), "V2 时点成员表尚不应存在");
            assertTrue(tableHasRow(st, "SELECT 1 FROM gw_admin_user WHERE username='legacyadmin'"), "存量管理员应已播种");
        }
    }

    @Test
    @Order(2)
    void v3Migrate_producesIdentityModel() throws Exception {
        try (Connection c = conn(); Statement st = c.createStatement()) {
            // RED 语义：V3 文件缺失在此给出明确的失败原因（而非下游表缺失的间接错误）
            assertTrue(migrationExists("V3__identity_and_permission.sql"),
                    "V3__identity_and_permission.sql 缺失——T003 迁移未实现");
            execMigration(st, "V3__identity_and_permission.sql");

            // ① 6 新表全部存在
            for (String table : new String[]{"gw_team", "gw_member", "gw_team_member",
                    "gw_login_identity", "gw_identity_source", "gw_sync_run"}) {
                assertTrue(tableExists(st, table), "新表应存在: " + table);
            }
            // ⑤ gw_admin_user 已删除
            assertFalse(tableExists(st, "gw_admin_user"), "gw_admin_user 应已退役删除");
            // ⑦ 扩展列存在
            assertTrue(columnExists(st, "gw_app", "team_id"), "gw_app.team_id 应存在");
            assertTrue(columnExists(st, "gw_api_key", "owner_member_id"), "gw_api_key.owner_member_id 应存在");
            assertTrue(columnExists(st, "gw_api_key", "issued_by_member_id"), "gw_api_key.issued_by_member_id 应存在");
            // ② 默认团队种子
            long defaultTeamId = scalar(st, "SELECT id FROM gw_team WHERE code='default'");
            assertTrue(defaultTeamId > 0, "默认团队（code=default）应已种子");
            assertEquals("默认团队", scalarStr(st, "SELECT name FROM gw_team WHERE code='default'"));
            // ③ 存量应用全部回填默认团队
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT team_id FROM gw_app WHERE app_code IN ('proj-a','proj-b')")) {
                try (ResultSet rs = ps.executeQuery()) {
                    int rows = 0;
                    while (rs.next()) {
                        rows++;
                        assertEquals(defaultTeamId, rs.getLong(1), "存量应用应回填默认团队");
                    }
                    assertEquals(2, rows, "两条存量应用都应回填");
                }
            }
            // ④ 存量管理员迁移为 PLATFORM_ADMIN 成员（密码/状态原样保留）
            assertTrue(tableHasRow(st, "SELECT 1 FROM gw_member WHERE username='legacyadmin' " +
                    "AND global_role='PLATFORM_ADMIN' AND source='LOCAL' AND status=1 AND password_hash='$2a$10$legacyhash'"),
                    "存量管理员应迁移为 PLATFORM_ADMIN 成员且凭据原样保留");
            // ④b 并入默认团队
            assertTrue(tableHasRow(st, "SELECT 1 FROM gw_team_member tm " +
                    "JOIN gw_member m ON tm.member_id=m.id JOIN gw_team t ON tm.team_id=t.id " +
                    "WHERE m.username='legacyadmin' AND t.code='default' AND tm.team_role='MEMBER'"),
                    "存量成员应并入默认团队");
            // ⑥ 唯一键就位（data-model.md 各表唯一键）
            Set<String> idx = indexes(st);
            for (String expected : new String[]{"uk_team_code", "uk_team_source_ext", "uk_member_username",
                    "uk_member_phone", "uk_member_email", "uk_team_member", "uk_login_identity", "uk_identity_source_type"}) {
                assertTrue(idx.contains(expected), "唯一键应存在: " + expected);
            }
        }
    }

    // ===== 迁移脚本执行（与既有 IT 的重定向策略同构） =====

    private static boolean migrationExists(String name) {
        return IdentitySchemaMigrationIntegrationTest.class.getResource("/db/migration/" + name) != null;
    }

    private static void execMigration(Statement st, String name) throws Exception {
        for (String sql : statementsOf(name)) {
            st.execute(sql);
        }
    }

    /** 读取 migration 脚本 → 库名重定向到测试库 → 去注释按分号切句（与 DataPlaneIntegrationTest 同构）。 */
    private static List<String> statementsOf(String name) throws Exception {
        try (var in = IdentitySchemaMigrationIntegrationTest.class.getResourceAsStream("/db/migration/" + name)) {
            if (in == null) {
                throw new IllegalStateException(name + " 不在 classpath（bootstrap resources db/migration）");
            }
            String redirected = new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("zone_llm_gateway", MIG_DB);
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

    // ===== 断言辅助 =====

    private static Connection conn() throws SQLException {
        return DriverManager.getConnection(MIG_URL, "root", "rootroot");
    }

    private static long scalar(Statement st, String sql) throws SQLException {
        try (ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static String scalarStr(Statement st, String sql) throws SQLException {
        try (ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }

    private static boolean tableHasRow(Statement st, String sql) throws SQLException {
        try (ResultSet rs = st.executeQuery(sql)) {
            return rs.next();
        }
    }

    private static boolean tableExists(Statement st, String table) throws SQLException {
        try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema='" + MIG_DB + "' AND table_name='" + table + "'")) {
            rs.next();
            return rs.getLong(1) == 1;
        }
    }

    private static boolean columnExists(Statement st, String table, String column) throws SQLException {
        try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_schema='" + MIG_DB + "' AND table_name='" + table + "' AND column_name='" + column + "'")) {
            rs.next();
            return rs.getLong(1) == 1;
        }
    }

    private static Set<String> indexes(Statement st) throws SQLException {
        Set<String> names = new HashSet<>();
        try (ResultSet rs = st.executeQuery("SELECT DISTINCT index_name FROM information_schema.statistics " +
                "WHERE table_schema='" + MIG_DB + "'")) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }
}

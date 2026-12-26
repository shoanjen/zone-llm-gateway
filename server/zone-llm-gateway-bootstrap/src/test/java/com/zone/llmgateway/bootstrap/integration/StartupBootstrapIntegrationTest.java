package com.zone.llmgateway.bootstrap.integration;

import com.zone.llmgateway.bootstrap.GatewayApplication;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 启动引导集成测试（批 1 首次安装可用性）：空库 + 初始密码 + 演示数据开关 →
 * 上下文启动即由 GatewayStartupRunner 完成首管理员（BCrypt）/ Playground 种子 / 演示数据导入。
 * 库名/Redis 库序号经 -Dgw.it.db-name / -Dgw.it.redis-db 覆盖（批 0 隔离参数），缺省登记在册测试库。
 * <p>注意：Runner 在上下文加载期即访问数据库，故建库必须先于上下文——@BeforeAll 须为静态
 * （PER_CLASS 生命周期下实例先于 @BeforeAll 创建、上下文随之早启，会撞「库未建」）。</p>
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
                "llm-gateway.admin-username=bootadmin",
                "llm-gateway.admin-password=boot-pass-123",
                "llm-gateway.demo-seed=true",
        })
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class StartupBootstrapIntegrationTest {

    /** 集成测试独占库（-Dgw.it.db-name 覆盖），与本仓其他集成测试同一隔离机制。 */
    private static final String IT_DB = System.getProperty("gw.it.db-name", "zone_llm_gateway_test");
    private static final String TEST_DB_URL =
            "jdbc:mysql://localhost:3306/" + IT_DB + "?useSSL=false&allowPublicKeyRetrieval=true";

    @BeforeAll
    static void prepareEmptyDatabase() throws Exception {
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

    @AfterAll
    static void cleanup() throws Exception {
        try (Connection conn = DriverManager.getConnection(
                "jdbc:mysql://localhost:3306/?useSSL=false&allowPublicKeyRetrieval=true", "root", "rootroot");
             Statement st = conn.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS " + IT_DB);
        }
    }

    @Test
    @Order(1)
    void freshDatabase_shouldBootstrapAdminPlaygroundAndDemo() throws Exception {
        try (Connection conn = DriverManager.getConnection(TEST_DB_URL, "root", "rootroot");
             Statement st = conn.createStatement()) {
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_member WHERE username='bootadmin'"),
                    "首管理员应已创建为成员");
            ResultSet rs = st.executeQuery(
                    "SELECT password_hash, global_role, source FROM gw_member WHERE username='bootadmin'");
            assertTrue(rs.next());
            assertNotEquals("boot-pass-123", rs.getString(1), "密码不得明文入库");
            assertEquals("PLATFORM_ADMIN", rs.getString(2), "首管理员应为平台管理员成员");
            assertEquals("LOCAL", rs.getString(3));
            assertEquals(1, count(st,
                    "SELECT COUNT(*) FROM gw_team_member tm JOIN gw_member m ON tm.member_id=m.id "
                            + "JOIN gw_team t ON tm.team_id=t.id WHERE m.username='bootadmin' AND t.code='default'"),
                    "首成员应并入默认团队");
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_team WHERE code='default'"),
                    "默认团队应已存在（V3 种子或首建）");
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_app WHERE app_code='playground'"),
                    "Playground 虚拟应用应已补建");
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_provider WHERE code='demo-mock'"),
                    "演示厂商应已导入");
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_channel WHERE code='demo-channel'"),
                    "演示渠道应已导入");
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_model WHERE model_name='demo-chat'"),
                    "演示模型应已导入");
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_route WHERE alias='demo-chat'"),
                    "演示路由应已导入");
            assertEquals(1, count(st,
                    "SELECT COUNT(*) FROM gw_route_target rt JOIN gw_route r ON rt.route_id = r.id "
                            + "WHERE r.alias = 'demo-chat'"),
                    "演示路由应有一个候选");
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_app WHERE app_code='demo-app'"),
                    "演示应用应已导入");
        }
    }

    private long count(Statement st, String sql) throws Exception {
        ResultSet rs = st.executeQuery(sql);
        assertTrue(rs.next());
        return rs.getLong(1);
    }    private static String loadSchema() throws Exception {
        // V1 建表 + V2 日志退役 + V3 身份与权限（批 2）：三段拼后统一重定向到测试库
        StringBuilder sb = new StringBuilder();
        for (String name : new String[]{"V1__init_schema.sql", "V2__migrate_logging_to_platform.sql",
                "V3__identity_and_permission.sql", "V4__usage_governance.sql", "V5__approval_workflow.sql",
                    "V6__operation_audit.sql"}) {
            try (var in = StartupBootstrapIntegrationTest.class.getResourceAsStream("/db/migration/" + name)) {
                if (in == null) {
                    throw new IllegalStateException(name + " 不在 classpath（bootstrap resources db/migration）");
                }
                sb.append(new String(in.readAllBytes(), StandardCharsets.UTF_8)).append("\n");
            }
        }
        return sb.toString();
    }

    private static List<String> splitStatements(String big) {
        // schema.sql 面向开发库；测试统一重定向到自己的测试库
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

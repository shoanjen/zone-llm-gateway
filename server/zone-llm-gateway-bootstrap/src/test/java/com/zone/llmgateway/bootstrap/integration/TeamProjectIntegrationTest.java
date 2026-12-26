package com.zone.llmgateway.bootstrap.integration;

import com.zone.llmgateway.bootstrap.GatewayApplication;
import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.service.request.AppUpsertReq;
import com.zone.llmgateway.service.request.TeamUpsertReq;
import com.zone.llmgateway.service.service.AppAdminService;
import com.zone.llmgateway.service.service.TeamAdminService;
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * US1 团队与项目地基集成测试（批 2 T018，故事级独立判据）：
 * 团队 CRUD/编码唯一、项目挂团队与迁移（teamId 校验 BIZ-4004）、团队删除守卫（有项目拒绝），
 * 以及不限量分页——501 项目/201 密钥超旧固定上限（500/200）后分页完整、单页钳制 1000（FR-005/SC-006）。
 * 直接装配应用服务（签名字段为 HTTP 层关注点，由 e2e/RBAC IT 覆盖）；库为本 IT 独占重建。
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
class TeamProjectIntegrationTest {

    private static final String IT_DB = System.getProperty("gw.it.db-name", "zone_llm_gateway_test");
    private static final String TEST_DB_URL =
            "jdbc:mysql://localhost:3306/" + IT_DB + "?useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8";

    @Autowired
    private TeamAdminService teamAdminService;
    @Autowired
    private AppAdminService appAdminService;
    @Autowired
    private TeamRepository teamRepository;
    @Autowired
    private AppRepository appRepository;
    @Autowired
    private ApiKeyRepository apiKeyRepository;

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
    void teamCrud_andUniqueCode() {
        TeamUpsertReq t1 = new TeamUpsertReq();
        t1.setCode("t1");
        t1.setName("团队一");
        var created = teamAdminService.create(t1);
        assertEquals("t1", created.code());
        assertTrue(created.id() > 0);

        TeamUpsertReq dup = new TeamUpsertReq();
        dup.setCode("t1");
        dup.setName("重复");
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class, () -> teamAdminService.create(dup));
        assertEquals("BIZ-4005", ex.getError().getCode());

        TeamUpsertReq t2 = new TeamUpsertReq();
        t2.setCode("t2");
        t2.setName("团队二");
        teamAdminService.create(t2);
        assertTrue(teamRepository.findByCode("t2") != null);
    }

    @Test
    @Order(2)
    void projectTeamBinding_andValidation() {
        TeamUpsertReq req = new TeamUpsertReq();
        req.setId(teamRepository.findByCode("t1").getId());
        req.setName("团队一");
        var t1 = req.getId();
        var app = appAdminService.create(newAppReq("it-a", "项目A", t1));
        assertEquals(t1, app.teamId(), "创建应带团队归属");
        assertEquals("团队一", app.teamName());

        AppUpsertReq move = new AppUpsertReq();
        move.setId(app.id());
        move.setTeamId(teamRepository.findByCode("t2").getId());
        var moved = appAdminService.update(move);
        assertEquals("团队二", moved.teamName(), "更新应迁移团队归属");

        AppUpsertReq bad = new AppUpsertReq();
        bad.setId(app.id());
        bad.setTeamId(9999L);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class, () -> appAdminService.update(bad));
        assertEquals("BIZ-4004", ex.getError().getCode(), "团队不存在应 404");
    }

    @Test
    @Order(3)
    void teamDeleteGuard_withProjects() {
        long t1 = teamRepository.findByCode("t1").getId();
        // 给 t1 挂一个项目（直插库绕开 appCode 语义）
        try (Connection c = conn(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO gw_app (app_code, name, team_id) VALUES ('guard-app', '守卫项目', ?)")) {
            ps.setLong(1, t1);
            ps.executeUpdate();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        var t1req = new com.zone.llmgateway.service.request.IdReq();
        t1req.setId(t1);
        ZoneBusinessException ex = assertThrows(ZoneBusinessException.class, () -> teamAdminService.delete(t1req));
        assertEquals("BIZ-4005", ex.getError().getCode(), "有项目的团队不可删除");
        // 清掉项目后可删
        try (Connection c = conn(); Statement st = c.createStatement()) {
            st.execute("DELETE FROM gw_app WHERE app_code='guard-app'");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        var deleted = teamAdminService.delete(t1req);
        assertEquals(t1, deleted.id());
    }

    @Test
    @Order(4)
    void paginationBeyondLegacyCaps() {
        // 1001 个项目（触发 1000 单页钳制并超旧 500 上限）+ 201 把密钥（超旧 200 上限）
        long t2 = teamRepository.findByCode("t2").getId();
        long appId = appRepository.page(new PageQuery(1, 1, null)).records().get(0).getId();
        try (Connection c = conn()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO gw_app (app_code, name, team_id) VALUES (?, ?, ?)")) {
                for (int i = 1; i <= 1001; i++) {
                    ps.setString(1, String.format("pag-%04d", i));
                    ps.setString(2, "分页项目" + i);
                    ps.setLong(3, t2);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO gw_api_key (app_id, name, key_prefix, salt, key_hash, status) "
                            + "VALUES (?, 'bulk-key', ?, ?, ?, 1)")) {
                for (int i = 1; i <= 201; i++) {
                    ps.setLong(1, appId);
                    ps.setString(2, String.format("sk%012d", i));
                    ps.setString(3, String.format("salt%012d", i));
                    ps.setString(4, String.format("%064x", i));
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        // 项目：总数完整可达（旧实现单页 500 截断不可见）
        PageResult<com.zone.llmgateway.domain.entity.App> appPage =
                appRepository.page(new PageQuery(1, 300, null));
        assertTrue(appPage.total() >= 1001, "项目总数应 ≥ 1001（分页完整），实际 " + appPage.total());
        // 单页钳制放宽为 1000：size 5000 → 实际取 1000（总量 1003 > 钳制值，真实触钳）
        assertEquals(1000, appRepository.page(new PageQuery(1, 5000, null)).records().size());
        // 密钥：201 把一页取全（旧钳制 200 会截断到 200）
        PageResult<ApiKey> keyPage =
                apiKeyRepository.pageByApp(new ApiKeyRepository.KeyPageQuery(appId, 1, 300, null, null));
        assertEquals(201, keyPage.records().size(), "密钥单页应完整 201 条（旧钳制 200 已放宽）");
        assertEquals(201, keyPage.total());
    }

    // ===== 辅助 =====

    private AppUpsertReq newAppReq(String code, String name, Long teamId) {
        AppUpsertReq req = new AppUpsertReq();
        req.setAppCode(code);
        req.setName(name);
        req.setTeamId(teamId);
        return req;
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
            try (var in = TeamProjectIntegrationTest.class.getResourceAsStream("/db/migration/" + name)) {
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

package com.zone.llmgateway.bootstrap.integration;

import com.zone.llmgateway.bootstrap.GatewayApplication;
import com.zone.llmgateway.service.request.SetupAdminReq;
import com.zone.llmgateway.service.response.SetupStatusRes;
import com.zone.llmgateway.service.request.SetupIdentitySourceReq;
import com.zone.llmgateway.service.service.SetupAppService;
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
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * US4 初始化向导集成测试（批 2 T043，故事级独立判据 = SC-001 后端链）：
 * fresh 库（V1+V2+V3，零成员）→ status=未初始化 → 向导建超管（即登录态语义出 token）→
 * 可选身份源（skipTest）→ status=已初始化 → 写端点全部 BIZ-7007（窗口关闭）。
 * 环境变量首管理员引导不触发（未设 LLM_GW_ADMIN_PASSWORD），纯向导路径。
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
class SetupWizardIntegrationTest {

    private static final String IT_DB = System.getProperty("gw.it.db-name", "zone_llm_gateway_test");

    @Autowired
    private SetupAppService setupAppService;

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
    void freshInstall_statusNotInitialized() {
        SetupStatusRes res = setupAppService.status();
        assertFalse(res.initialized(), "fresh 库零成员应为未初始化");
    }

    @Test
    @Order(2)
    void wizard_createsSuperAdmin_withSession() {
        SetupAdminReq adminReq = new SetupAdminReq();
        adminReq.setUsername("wizadmin");
        adminReq.setPassword("passw0rd1");
        adminReq.setName("向导管理员");
        var res = setupAppService.admin(adminReq);
        assertEquals("wizadmin", res.username());
        assertTrue(res.token() != null && !res.token().isBlank(), "向导完成应即时登录（token）");
    }

    @Test
    @Order(3)
    void wizard_identitySource_skipTest_saves() {
        SetupIdentitySourceReq req = new SetupIdentitySourceReq();
        req.setType("FEISHU");
        req.setCredential(new HashMap<>(java.util.Map.of("appKey", "cli_x", "appSecret", "sec_x")));
        req.setSkipTest(true);
        var res = setupAppService.identitySource(req,
                new com.zone.llmgateway.domain.valueobject.AdminSession("1", "wizadmin", "PLATFORM_ADMIN"));
        assertTrue(res.enabled());
        assertEquals("••••", res.credentialMasked(), "凭据只出掩码");
    }

    @Test
    @Order(4)
    void windowClosed_afterInitialization() {
        assertTrue(setupAppService.status().initialized());
        SetupAdminReq second = new SetupAdminReq();
        second.setUsername("second");
        second.setPassword("passw0rd1");
        ZoneBusinessException ex1 = assertThrows(ZoneBusinessException.class,
                () -> setupAppService.admin(second));
        assertEquals("BIZ-7007", ex1.getError().getCode());
        ZoneBusinessException ex2 = assertThrows(ZoneBusinessException.class,
                () -> setupAppService.identitySource(wizardReq(), null));
        assertEquals("BIZ-7007", ex2.getError().getCode());
    }

    private SetupIdentitySourceReq wizardReq() {
        SetupIdentitySourceReq req = new SetupIdentitySourceReq();
        req.setType("WECOM");
        return req;
    }

    private static String loadSchema() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (String name : new String[]{"V1__init_schema.sql", "V2__migrate_logging_to_platform.sql",
                "V3__identity_and_permission.sql",
                "V4__usage_governance.sql", "V5__approval_workflow.sql",
                    "V6__operation_audit.sql"}) {
            try (var in = SetupWizardIntegrationTest.class.getResourceAsStream("/db/migration/" + name)) {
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

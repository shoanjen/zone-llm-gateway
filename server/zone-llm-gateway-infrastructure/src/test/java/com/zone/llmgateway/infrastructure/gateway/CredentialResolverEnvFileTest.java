package com.zone.llmgateway.infrastructure.gateway;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 凭据回退读取根 .env（spec provider-management R6 / design D7）：免重启生效、优先级、缓存失效。
 */
class CredentialResolverEnvFileTest {

    @TempDir
    Path dir;

    private Path writeEnv(String content) throws Exception {
        Path f = dir.resolve(".env");
        Files.write(f, content.getBytes(StandardCharsets.UTF_8));
        return f;
    }

    @Test
    void envRefMissingInProcess_shouldFallbackToEnvFile() throws Exception {
        // 变量名保证不在进程环境中（TEST_ 前缀 + 随机性）
        Path f = writeEnv("# comment\n\nMOONSHOT_TEST_KEY_9x=sk-fake-abc123\n");
        CredentialResolver r = new CredentialResolver();
        r.setEnvFile(f.toString());

        CredentialResolver.Resolved ok = r.resolve("ENV_REF", "MOONSHOT_TEST_KEY_9x", null);
        assertEquals(CredentialResolver.Status.OK, ok.status());
        assertEquals("sk-fake-abc123", ok.apiKey());
    }

    @Test
    void bothMissing_shouldStayUnconfigured() {
        CredentialResolver r = new CredentialResolver();
        r.setEnvFile(dir.resolve("not-exist.env").toString());
        CredentialResolver.Resolved u = r.resolve("ENV_REF", "DEFINITELY_NOT_SET_ENV_9x", null);
        assertEquals(CredentialResolver.Status.UNCONFIGURED, u.status());
        assertTrue(u.reason().contains("DEFINITELY_NOT_SET_ENV_9x"));
    }

    @Test
    void envFileNotConfigured_shouldKeepLegacyBehavior() throws Exception {
        writeEnv("SHOULD_NOT_READ_KEY_9x=leak\n");
        CredentialResolver r = new CredentialResolver(); // 未 setEnvFile → 禁用回退
        CredentialResolver.Resolved u = r.resolve("ENV_REF", "SHOULD_NOT_READ_KEY_9x", null);
        assertEquals(CredentialResolver.Status.UNCONFIGURED, u.status(), "未配置 env-file 时行为与旧版一致");
    }

    @Test
    void processEnvWinsOverFile() throws Exception {
        // PATH 一定存在于进程环境；文件里写同名变量不应覆盖
        Path f = writeEnv("PATH=/from/file\n");
        CredentialResolver r = new CredentialResolver();
        r.setEnvFile(f.toString());
        CredentialResolver.Resolved ok = r.resolve("ENV_REF", "PATH", null);
        assertEquals(CredentialResolver.Status.OK, ok.status());
        assertEquals(System.getenv("PATH").trim(), ok.apiKey());
    }

    @Test
    void invalidate_shouldPickUpNewValueImmediately() throws Exception {
        Path f = writeEnv("RELOAD_TEST_KEY_9x=old-value\n");
        CredentialResolver r = new CredentialResolver();
        r.setEnvFile(f.toString());
        assertEquals("old-value", r.resolve("ENV_REF", "RELOAD_TEST_KEY_9x", null).apiKey());

        // 模拟管理面 RootEnvWriter 写入新值（不经过 setEnvFile）
        Files.write(f, "RELOAD_TEST_KEY_9x=new-value\n".getBytes(StandardCharsets.UTF_8));
        r.invalidateEnvFileCache(); // ProviderController 保存后调用
        assertEquals("new-value", r.resolve("ENV_REF", "RELOAD_TEST_KEY_9x", null).apiKey());
    }

    @Test
    void parser_shouldHandleExportQuotesAndComments() throws Exception {
        Path f = writeEnv("""
                # 注释行
                export EXPORTED_KEY_9x=plain
                QUOTED_KEY_9x="with space"
                SINGLE_QUOTED_KEY_9x='sq-val'
                NO_EQ_LINE
                """);
        CredentialResolver r = new CredentialResolver();
        r.setEnvFile(f.toString());
        assertEquals("plain", r.resolve("ENV_REF", "EXPORTED_KEY_9x", null).apiKey());
        assertEquals("with space", r.resolve("ENV_REF", "QUOTED_KEY_9x", null).apiKey());
        assertEquals("sq-val", r.resolve("ENV_REF", "SINGLE_QUOTED_KEY_9x", null).apiKey());
    }
}

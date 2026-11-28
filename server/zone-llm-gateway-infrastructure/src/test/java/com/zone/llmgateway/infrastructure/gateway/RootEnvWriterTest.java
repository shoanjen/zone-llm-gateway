package com.zone.llmgateway.infrastructure.gateway;

import com.zone.llmgateway.common.config.GatewayProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 根 .env 受控写入（spec provider-management R6 / design D7）：追加/覆盖/保留其余行/校验/未配置禁用。
 */
class RootEnvWriterTest {

    @TempDir
    Path dir;

    private RootEnvWriter writer(String envFilePath) {
        GatewayProperties props = new GatewayProperties();
        props.setEnvFile(envFilePath == null ? "" : envFilePath);
        return new RootEnvWriter(props);
    }

    private Path existingEnv() throws Exception {
        Path f = dir.resolve(".env");
        Files.writeString(f, "# 已有注释行\nZHIPU_API_KEY=old-secret\nOTHER_VAR=keep-me\n",
                StandardCharsets.UTF_8);
        return f;
    }

    @Test
    void append_shouldAddNewLineAndKeepExistingContent() throws Exception {
        Path f = existingEnv();
        writer(f.toString()).write("MOONSHOT_API_KEY", "sk-new-123");

        List<String> lines = Files.readAllLines(f);
        assertEquals(List.of("# 已有注释行", "ZHIPU_API_KEY=old-secret", "OTHER_VAR=keep-me",
                "MOONSHOT_API_KEY=sk-new-123"), lines);
    }

    @Test
    void overwrite_shouldReplaceValueOnly() throws Exception {
        Path f = existingEnv();
        writer(f.toString()).write("ZHIPU_API_KEY", "rotated-secret");

        List<String> lines = Files.readAllLines(f);
        assertEquals("# 已有注释行", lines.get(0));
        assertEquals("ZHIPU_API_KEY=rotated-secret", lines.get(1));
        assertEquals("OTHER_VAR=keep-me", lines.get(2), "其余行保持不变");
        assertEquals(3, lines.size(), "不产生重复行");
    }

    @Test
    void write_whenFileMissing_shouldCreateWith600() throws Exception {
        Path f = dir.resolve("fresh.env");
        writer(f.toString()).write("NEW_TEST_KEY_9X", "v1");
        assertEquals("NEW_TEST_KEY_9X=v1", Files.readString(f).trim());
        assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(f));
    }

    @Test
    void invalidKeyName_shouldReject() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> writer(dir.resolve(".env").toString()).write("lower_case_key", "v"));
        assertTrue(ex.getMessage() != null && !ex.getMessage().isBlank());
        assertThrows(IllegalStateException.class,
                () -> writer(dir.resolve(".env").toString()).write("9STARTS_DIGIT", "v"));
    }

    @Test
    void blankOrMultilineValue_shouldReject() throws Exception {
        Path f = existingEnv();
        assertThrows(IllegalStateException.class, () -> writer(f.toString()).write("KEY_A_9X", " "));
        assertThrows(IllegalStateException.class, () -> writer(f.toString()).write("KEY_A_9X", "line1\nline2"));
        assertEquals(3, Files.readAllLines(f).size(), "校验失败不落盘");
    }

    @Test
    void notConfigured_shouldThrowBadRequest() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> writer(null).write("ANY_KEY_9x", "v"));
        assertTrue(ex.getMessage() != null && !ex.getMessage().isBlank());
        assertTrue(ex.getMessage().contains("env-file"));
    }

    @Test
    void concurrentWrites_shouldNotInterleave() throws Exception {
        Path f = existingEnv();
        RootEnvWriter w = writer(f.toString());
        List<Thread> threads = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            int n = i;
            Thread t = new Thread(() -> w.write("PARALLEL_KEY_" + n + "_X", "v" + n));
            threads.add(t);
            t.start();
        }
        for (Thread t : threads) {
            t.join(5000);
        }
        List<String> lines = Files.readAllLines(f);
        assertEquals(3 + 8, lines.size(), "8 次并发写入各占一行且无交错损坏");
        // 注释行不含 =，只校验新增的 8 行完整（无半截/交错行）
        assertEquals(8, lines.stream().filter(l -> l.startsWith("PARALLEL_KEY_")).count());
        assertTrue(lines.stream().filter(l -> l.startsWith("PARALLEL_KEY_"))
                .allMatch(l -> l.matches("PARALLEL_KEY_\\d_X=v\\d")), "无半截行/串行行");
    }
}

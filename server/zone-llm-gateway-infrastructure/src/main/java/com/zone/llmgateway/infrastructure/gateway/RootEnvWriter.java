package com.zone.llmgateway.infrastructure.gateway;


import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

/**
 * 工作区根 .env 受控写入（design D7）：同名变量原值替换、否则追加，保留其余行/注释/顺序。
 * 原子写（同目录临时文件 + rename）+ 进程内锁 + 跨进程 FileLock（sidecar .env.lock）；
 * 只写配置项 llm-gateway.env-file 指向的文件，绝不写本项目目录内任何文件。
 */
@Component
@RequiredArgsConstructor
public class RootEnvWriter {

    /**
     * <厂商>_API_KEY 命名惯例（全大写字母/数字/下划线，首字符字母）
     */
    private static final Pattern ENV_KEY = Pattern.compile("^[A-Z][A-Z0-9_]*$");
    private static final Pattern LINE = Pattern.compile("^(export\\s+)?(%s)=.*$");

    private final GatewayProperties props;

    /**
     * 进程内串行化（admin 低频写入）
     */
    private final ReentrantLock writeLock = new ReentrantLock();

    /**
     * 写入/更新根 .env 变量。
     *
     * @throws IllegalStateException 输入校验失败或 IO 失败（管理面服务层翻译为 BIZ 错误码）
     */
    public void write(String key, String value) {
        if (props.getEnvFile() == null || props.getEnvFile().isBlank()) {
            throw new IllegalStateException(
                    "未配置 llm-gateway.env-file（start.sh 未传入），无法写入 API Key");
        }
        if (key == null || !ENV_KEY.matcher(key.trim()).matches()) {
            throw new IllegalStateException(
                    "环境变量名须为全大写字母/数字/下划线（如 MOONSHOT_API_KEY）");
        }
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("API Key 不能为空");
        }
        if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            throw new IllegalStateException("API Key 不能包含换行符");
        }
        String k = key.trim();
        Path target = Paths.get(props.getEnvFile());
        Path dir = target.toAbsolutePath().getParent();
        if (dir == null) {
            throw new IllegalStateException("env-file 路径非法: " + props.getEnvFile());
        }

        writeLock.lock();
        try {
            Path lockFile = dir.resolve(target.getFileName() + ".lock");
            try (java.nio.channels.FileChannel lc = java.nio.channels.FileChannel.open(
                    lockFile, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE);
                 java.nio.channels.FileLock ignored = lc.lock()) {
                List<String> lines = Files.exists(target)
                        ? new ArrayList<>(Files.readAllLines(target, StandardCharsets.UTF_8))
                        : new ArrayList<>();
                Pattern line = Pattern.compile(LINE.pattern().formatted(Pattern.quote(k)));
                boolean replaced = false;
                for (int i = 0; i < lines.size(); i++) {
                    if (line.matcher(lines.get(i)).matches()) {
                        lines.set(i, k + "=" + value);
                        replaced = true;
                        break;
                    }
                }
                if (!replaced) {
                    // Files.write(lines) 逐行补行分隔符，直接追加即可
                    lines.add(k + "=" + value);
                }
                atomicWrite(target, lines);
                ZoneLog.info("RootEnvWriter", "write", "根 .env 已更新变量 {}（文件 {}）", k, target.getFileName());
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (IOException e) {
            ZoneLog.error("RootEnvWriter", "write", "根 .env 写入失败: {}", e.getMessage());
            throw new IllegalStateException("根 .env 写入失败: " + e.getMessage());
        } finally {
            writeLock.unlock();
        }
    }

    private void atomicWrite(Path target, List<String> lines) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(tmp, lines, StandardCharsets.UTF_8);
        // 保留原文件权限（新建时 600，对齐工作区 AGENTS「根 .env 权限 600」）
        try {
            Set<PosixFilePermission> perms = Files.exists(target)
                    ? Files.getPosixFilePermissions(target)
                    : PosixFilePermissions.fromString("rw-------");
            Files.setPosixFilePermissions(tmp, perms);
        } catch (UnsupportedOperationException ignored) {
            // 非 POSIX 文件系统（权限保持默认）
        }
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}

package com.zone.llmgateway.infrastructure.gateway;

import com.zone.llmgateway.common.util.AesGcm;
import com.zone.middleware.log.ZoneLog;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 渠道凭据解引用（FR-05）：
 * - ENV_REF：先读进程环境（scripts/start.sh 已 source 工作区根 .env）；缺失时回退解析根 .env 文件
 * （design D7：管理面写入的新密钥免重启生效；进程 getenv 拿不到运行中追加的变量），5s TTL 缓存；
 * 两者均缺失返回待配置信号；
 * - ENCRYPTED：AES-256-GCM 解密密文（主密钥 = LLM_GW_MASTER_KEY env，缺省 dev 派生值 + WARN）；
 * - NONE：mock 等无凭据渠道，返回 null。
 */
@Component
public class CredentialResolver {

    /**
     * 根 .env 回退解析缓存 TTL（配合管理面保存后主动失效，兜底 5s）
     */
    private static final long ENV_FILE_TTL_MS = 5_000;
    private volatile SecretKey masterKey;
    /**
     * 工作区根 .env 绝对路径（start.sh 传入；未配置则回退读取禁用，行为与旧版一致）
     */
    @Value("${llm-gateway.env-file:}")
    private String envFile;
    private volatile Map<String, String> envFileCache;
    private volatile long envFileLoadedAt;

    /**
     * 测试/集成装配用（Spring 装配走 @Value 字段）
     */
    public void setEnvFile(String envFile) {
        this.envFile = envFile;
        invalidateEnvFileCache();
    }

    public Resolved resolve(String mode, String envRef, String cipher) {
        return switch (mode) {
            case "NONE" -> Resolved.ok(null);
            case "ENV_REF" -> {
                if (envRef == null || envRef.isBlank()) {
                    yield Resolved.unconfigured("credential_ref 未设置");
                }
                String value = System.getenv(envRef);
                if (value == null || value.isBlank()) {
                    value = fromEnvFile(envRef); // 回退：管理面写入的新密钥免重启生效（design D7）
                }
                if (value == null || value.isBlank()) {
                    yield Resolved.unconfigured("环境变量 " + envRef + " 不存在（请检查工作区根 .env）");
                }
                yield Resolved.ok(value.trim());
            }
            case "ENCRYPTED" -> {
                if (cipher == null || cipher.isBlank()) {
                    yield Resolved.unconfigured("credential_cipher 为空");
                }
                try {
                    yield Resolved.ok(AesGcm.decrypt(cipher, masterSecret()));
                } catch (Exception e) {
                    ZoneLog.error("CredentialResolver", "resolve", "渠道凭据解密失败：{}", e.getMessage());
                    yield Resolved.unconfigured("密文解密失败（主密钥不匹配或密文篡改）");
                }
            }
            default -> Resolved.unconfigured("未知凭据模式 " + mode);
        };
    }

    /**
     * 管理面写入根 .env 后主动失效（ProviderController 保存时调用，使新密钥立即可见）。
     */
    public void invalidateEnvFileCache() {
        envFileCache = null;
        envFileLoadedAt = 0;
    }

    /**
     * 回退读取根 .env：按行解析 KEY=VALUE（跳过注释/空行），5s TTL 缓存。未配置路径返回 null。
     */
    private String fromEnvFile(String key) {
        String file = envFile;
        if (file == null || file.isBlank()) {
            return null;
        }
        Map<String, String> map = envFileCache;
        long now = System.currentTimeMillis();
        if (map == null || now - envFileLoadedAt > ENV_FILE_TTL_MS) {
            synchronized (this) {
                map = envFileCache;
                now = System.currentTimeMillis();
                if (map == null || now - envFileLoadedAt > ENV_FILE_TTL_MS) {
                    map = loadEnvFile(file);
                    envFileCache = map;
                    envFileLoadedAt = now;
                }
            }
        }
        return map.get(key);
    }

    private Map<String, String> loadEnvFile(String file) {
        Map<String, String> out = new HashMap<>();
        try {
            Path path = Paths.get(file);
            if (!Files.isRegularFile(path)) {
                return out;
            }
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (String raw : lines) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                if (line.startsWith("export ")) {
                    line = line.substring(7).trim();
                }
                int eq = line.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String k = line.substring(0, eq).trim();
                String v = line.substring(eq + 1).trim();
                // 去除成对引号（shell source 语义）
                if (v.length() >= 2 && ((v.startsWith("\"") && v.endsWith("\""))
                        || (v.startsWith("'") && v.endsWith("'")))) {
                    v = v.substring(1, v.length() - 1);
                }
                out.put(k, v);
            }
        } catch (Exception e) {
            ZoneLog.warn("CredentialResolver", "loadEnvFile", "回退读取根 .env 失败: {} ({})", file, e.getMessage());
            return out;
        }
        return out;
    }

    private SecretKey masterSecret() {
        if (masterKey == null) {
            synchronized (this) {
                if (masterKey == null) {
                    masterKey = AesGcm.resolveMasterKey(System.getenv(AesGcm.MASTER_KEY_ENV));
                }
            }
        }
        return masterKey;
    }

    public enum Status {
        /**
         * 成功解出凭据（NONE 渠道返回 null 凭据但状态为 OK）
         */
        OK,
        /**
         * 凭据缺失/解密失败，渠道应标记待配置且不参与路由
         */
        UNCONFIGURED
    }

    public record Resolved(Status status, String apiKey, String reason) {
        public static Resolved ok(String apiKey) {
            return new Resolved(Status.OK, apiKey, null);
        }

        public static Resolved unconfigured(String reason) {
            return new Resolved(Status.UNCONFIGURED, null, reason);
        }
    }
}

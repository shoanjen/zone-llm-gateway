package com.zone.llmgateway.infrastructure.identity;

import com.zone.llmgateway.domain.gateway.IdentityAuthProvider;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 三家目录适配器共用骨架（US6）：凭据读取（IdentitySourceCredentialReader）+ token 进程内缓存
 * （60 分钟保守 TTL）+ ping 语义（拉一次部门列表即验证凭据/连通）。分页与字段映射在各家子类。
 */
public abstract class AbstractDirectoryClient implements IdentityAuthProvider {

    protected final IdentitySourceCredentialReader credentialReader;
    private final Map<String, CachedToken> tokens = new ConcurrentHashMap<>();

    protected AbstractDirectoryClient(IdentitySourceCredentialReader credentialReader) {
        this.credentialReader = credentialReader;
    }

    protected Map<String, String> config() {
        return credentialReader.read(source());
    }

    protected String configOr(Map<String, String> conf, String key) {
        String v = conf.get(key);
        return v == null ? "" : v;
    }

    /** URL 编码（授权页 query 值）。 */
    protected static String enc(String v) {
        return v == null ? "" : java.net.URLEncoder.encode(v, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** 缓存 token（各家 TTL 保守 60 分钟）。 */
    protected String cachedToken(String cacheKey, java.util.function.Supplier<String> loader) {
        CachedToken cached = tokens.get(cacheKey);
        if (cached != null && cached.expiresAt > System.currentTimeMillis()) {
            return cached.token;
        }
        String token = loader.get();
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("token 获取失败: " + cacheKey);
        }
        tokens.put(cacheKey, new CachedToken(token, System.currentTimeMillis() + 3_600_000));
        return token;
    }

    @Override
    public void ping() {
        credentialReader.read(source());
        listDepartments();
    }

    @Override
    public List<DirectoryUser> listUsers(String deptExternalId) {
        // 缺省：按部门逐个拉（三家覆盖）；适配器可覆写批量语义
        List<DirectoryUser> out = new java.util.ArrayList<>();
        for (DirectoryDept dept : listDepartments()) {
            out.addAll(listUsersOf(dept.externalId()));
        }
        return out;
    }

    /** 单部门成员拉取（子类实现）。 */
    protected abstract List<DirectoryUser> listUsersOf(String deptExternalId);

    record CachedToken(String token, long expiresAt) {
    }
}

package com.zone.llmgateway.service.service.impl;

import com.alibaba.fastjson2.JSON;
import com.zone.llmgateway.common.util.AesGcm;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.entity.IdentitySource;
import com.zone.llmgateway.domain.gateway.IdentityAuthProvider;
import com.zone.llmgateway.domain.repository.IdentitySourceRepository;
import com.zone.llmgateway.service.request.IdentitySourceSaveReq;
import com.zone.llmgateway.service.request.IdentitySourceStatusReq;
import com.zone.llmgateway.service.response.IdentitySourceRes;
import com.zone.llmgateway.service.response.IdentitySourceTestRes;
import com.zone.llmgateway.common.error.GatewayBizError;
import com.zone.llmgateway.service.service.IdentitySourceAdminService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import javax.crypto.SecretKey;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 身份源配置用例实现（US4）：type 限定三家外部源（LOCAL 恒可用不落表）、凭据 AES-GCM 密文
 * （复用 LLM_GW_MASTER_KEY，同渠道 ENCRYPTED 模式）、credential 缺省保持现值；
 * 探测经 IdentityAuthProvider SPI（无适配器=不可用，US6 落地三家实现）。
 */
@Service
public class IdentitySourceAdminServiceImpl implements IdentitySourceAdminService {

    /** 合法外部源类型。 */
    private static final Set<String> TYPES = Set.of("FEISHU", "WECOM", "DINGTALK");
    /** 凭据掩码（明文永不出口）。 */
    private static final String MASK = "••••";

    private final IdentitySourceRepository identitySourceRepository;
    private final Map<String, IdentityAuthProvider> providersBySource;
    private final SecureRandom random = new SecureRandom();

    public IdentitySourceAdminServiceImpl(IdentitySourceRepository identitySourceRepository,
                                          List<IdentityAuthProvider> providers) {
        this.identitySourceRepository = identitySourceRepository;
        this.providersBySource = providers.stream()
                .collect(Collectors.toMap(IdentityAuthProvider::source, Function.identity()));
    }

    @Override
    public List<IdentitySourceRes> page() {
        return guard("page", () -> identitySourceRepository.findAll().stream().map(this::toRes).toList());
    }

    @Override
    public IdentitySourceRes save(IdentitySourceSaveReq req) {
        return guard("save", () -> {
            String type = req.getType() == null ? "" : req.getType().trim();
            if (!TYPES.contains(type)) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "非法身份源类型: " + type);
            }
            IdentitySource existing = identitySourceRepository.findByType(type);
            String cipher = existing != null ? existing.getCredentialCipher() : null;
            if (req.getCredential() != null && !req.getCredential().isEmpty()) {
                cipher = AesGcm.encrypt(JSON.toJSONString(req.getCredential()), masterKey());
            }
            IdentitySource target = existing != null ? existing : new IdentitySource();
            boolean isNew = target.getId() == null;
            target.setType(type);
            if (req.getCredential() != null && !req.getCredential().isEmpty()) {
                target.setCredentialCipher(cipher);
            }
            if (req.getRedirectUri() != null && existing != null) {
                // redirectUri 并入凭据 JSON 一起加密（无独立列；重加密保原文）
                Map<String, Object> merged = new java.util.LinkedHashMap<>();
                String plain = cipher != null ? AesGcm.decrypt(cipher, masterKey()) : null;
                if (plain != null) {
                    merged.putAll(JSON.parseObject(plain));
                }
                merged.put("redirectUri", req.getRedirectUri());
                target.setCredentialCipher(AesGcm.encrypt(JSON.toJSONString(merged), masterKey()));
            }
            target.setSyncIntervalMinutes(req.getSyncIntervalMinutes() != null
                    ? req.getSyncIntervalMinutes() : (existing != null && existing.getSyncIntervalMinutes() != null ? existing.getSyncIntervalMinutes() : 0));
            Boolean enabled = req.getEnabled();
            target.setEnabled(enabled != null ? (enabled ? 1 : 0)
                    : (existing != null && existing.getEnabled() != null ? existing.getEnabled() : 0));
            identitySourceRepository.save(target);
            ZoneLog.info("IdentitySourceAdminService", "save", "身份源已保存: {} (enabled={})", type, target.isEnabled());
            if (Boolean.TRUE.equals(req.getSkipTest())) {
                return toRes(target);
            }
            IdentitySourceTestRes test = test(type);
            if (!test.ok()) {
                throw new ZoneBusinessException(GatewayBizError.IDENTITY_SOURCE_UNAVAILABLE,
                        "连通性测试失败：" + test.message());
            }
            return toRes(target);
        });
    }

    @Override
    public IdentitySourceRes status(IdentitySourceStatusReq req) {
        return guard("status", () -> {
            IdentitySource source = requireSource(req.getType());
            source.setEnabled(Boolean.TRUE.equals(req.getEnabled()) ? 1 : 0);
            identitySourceRepository.save(source);
            return toRes(source);
        });
    }

    @Override
    public IdentitySourceTestRes test(String type) {
        return guard("test", () -> {
            if (!TYPES.contains(type)) {
                return new IdentitySourceTestRes(false, "非法身份源类型", "BIZ-4001");
            }
            IdentitySource source = identitySourceRepository.findByType(type);
            if (source == null || source.getCredentialCipher() == null) {
                return new IdentitySourceTestRes(false, "身份源未配置凭据", "BIZ-7004");
            }
            IdentityAuthProvider provider = providersBySource.get(type);
            if (provider == null) {
                return new IdentitySourceTestRes(false, "该身份源适配器未装配", "BIZ-7004");
            }
            try {
                provider.ping();
                return new IdentitySourceTestRes(true, "连接正常", null);
            } catch (RuntimeException e) {
                ZoneLog.warn("IdentitySourceAdminService", "test", "身份源探测失败 {}: {}", type, e.getMessage());
                return new IdentitySourceTestRes(false, "连接失败：" + e.getMessage(), "BIZ-7004");
            }
        });
    }

    @Override
    public List<String> enabledTypes() {
        return guard("enabledTypes", () -> identitySourceRepository.findAll().stream()
                .filter(IdentitySource::isEnabled)
                .filter(s -> s.getCredentialCipher() != null)
                .map(IdentitySource::getType)
                .toList());
    }

    /**
     * 已启用身份源公开清单（含后端拼装授权页 URL，不含凭据）。
     */
    @Override
    public List<com.zone.llmgateway.service.response.PublicSourceRes> enabledSources() {
        return guard("enabledSources", () -> {
            List<com.zone.llmgateway.service.response.PublicSourceRes> out = new java.util.ArrayList<>();
            for (IdentitySource s : identitySourceRepository.findAll()) {
                if (!s.isEnabled() || s.getCredentialCipher() == null) {
                    continue;
                }
                String url = "";
                IdentityAuthProvider provider = providersBySource.get(s.getType());
                if (provider != null) {
                    try {
                        // 一次性 state（防伪），URL 服务端拼装、明文不出层（仅授权页 query）
                        byte[] st = new byte[8];
                        random.nextBytes(st);
                        String a = provider.authorizeUrl(HexFormat.of().formatHex(st));
                        url = a == null ? "" : a;
                    } catch (RuntimeException e) {
                        ZoneLog.warn("IdentitySourceAdminService", "enabledSources", "授权页拼装失败 {}: {}",
                                s.getType(), e.getMessage());
                    }
                }
                out.add(new com.zone.llmgateway.service.response.PublicSourceRes(s.getType(), true, url));
            }
            return out;
        });
    }

    private IdentitySource requireSource(String type) {
        IdentitySource source = identitySourceRepository.findByType(type);
        if (source == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "身份源未配置: " + type);
        }
        return source;
    }

    private IdentitySourceRes toRes(IdentitySource s) {
        return new IdentitySourceRes(s.getId(), s.getType(), s.isEnabled(),
                s.getCredentialCipher() != null, s.getCredentialCipher() == null ? null : MASK,
                s.getSyncIntervalMinutes() == null ? 0 : s.getSyncIntervalMinutes(),
                s.getLastSyncAt() == null ? null : s.getLastSyncAt().toString());
    }

    /** AesGcm 主密钥（dev 兜底派生；prod 由 LLM_GW_MASTER_KEY fail-fast）。 */
    private javax.crypto.SecretKey masterKey() {
        return AesGcm.resolveMasterKey(System.getenv(AesGcm.MASTER_KEY_ENV));
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛。 */
    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e.getMessage());
            throw e;
        }
    }
}

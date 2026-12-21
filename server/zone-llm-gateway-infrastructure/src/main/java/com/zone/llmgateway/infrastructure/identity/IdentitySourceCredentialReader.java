package com.zone.llmgateway.infrastructure.identity;

import com.alibaba.fastjson2.JSON;
import com.zone.llmgateway.common.util.AesGcm;
import com.zone.llmgateway.domain.entity.IdentitySource;
import com.zone.llmgateway.domain.repository.IdentitySourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 身份源凭据读取器（infra 内部）：按 type 读 gw_identity_source 密文 → AES-GCM 解密 →
 * Map（appKey/appSecret/corpId/agentId/redirectUri）。凭据缺失/解密失败抛 IllegalStateException
 * （SPI 调用方降级为不可用报告）。明文仅在服务层内存流转，不落日志。
 */
@Component
@RequiredArgsConstructor
public class IdentitySourceCredentialReader {

    private final IdentitySourceRepository identitySourceRepository;

    public Map<String, String> read(String type) {
        IdentitySource source = identitySourceRepository.findByType(type);
        if (source == null || source.getCredentialCipher() == null) {
            throw new IllegalStateException("身份源未配置凭据: " + type);
        }
        String plain = AesGcm.decrypt(source.getCredentialCipher(),
                AesGcm.resolveMasterKey(System.getenv(AesGcm.MASTER_KEY_ENV)));
        Map<String, String> out = new HashMap<>();
        com.alibaba.fastjson2.JSONObject obj = com.alibaba.fastjson2.JSON.parseObject(plain);
        if (obj != null) {
            for (String key : obj.keySet()) {
                String v = obj.getString(key);
                if (v != null) {
                    out.put(key, v);
                }
            }
        }
        return out;
    }
}

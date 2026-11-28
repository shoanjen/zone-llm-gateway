package com.zone.llmgateway.domain.gateway;

/**
 * 渠道凭据解析防腐接口：mode/ref/cipher → 生效密钥。
 * ENV_REF 环境变量引用 / ENCRYPTED AES-GCM 密文 / PLAIN 由基础设施实现。
 */
public interface ChannelCredentialResolver {

    Resolved resolve(String credentialMode, String credentialRef, String credentialCipher);

    enum Status {OK, FAIL}

    record Resolved(Status status, String apiKey, String reason) {
        public static Resolved ok(String apiKey) {
            return new Resolved(Status.OK, apiKey, null);
        }

        public static Resolved fail(String reason) {
            return new Resolved(Status.FAIL, null, reason);
        }
    }
}

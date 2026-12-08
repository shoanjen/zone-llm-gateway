package com.zone.llmgateway.domain.gateway;

/**
 * 渠道凭据解析防腐接口：mode/ref/cipher → 生效密钥。
 * ENV_REF 环境变量引用 / ENCRYPTED AES-GCM 密文 / PLAIN 由基础设施实现。
 */
public interface ChannelCredentialResolver {

    /**
     * 解析渠道凭据为生效密钥：按 credentialMode 解引用（NONE 无凭据/ENV_REF 环境变量/ENCRYPTED 密文解密），
     * 失败或待配置返回 FAIL（带原因），不抛异常。
     *
     * @param credentialMode 凭据模式：NONE/ENV_REF/ENCRYPTED
     * @param credentialRef 环境变量名（ENV_REF 模式）
     * @param credentialCipher AES-GCM 密文（ENCRYPTED 模式）
     * @return 解析结果：OK 携带生效密钥，FAIL 携带原因
     */
    Resolved resolve(String credentialMode, String credentialRef, String credentialCipher);

    enum Status {OK, FAIL}

    record Resolved(Status status, String apiKey, String reason) {
        /**
         * 构造成功结果。
         *
         * @param apiKey 生效密钥（无凭据渠道可为 null）
         * @return OK 状态结果
         */
        public static Resolved ok(String apiKey) {
            return new Resolved(Status.OK, apiKey, null);
        }

        /**
         * 构造失败/待配置结果。
         *
         * @param reason 失败原因
         * @return FAIL 状态结果
         */
        public static Resolved fail(String reason) {
            return new Resolved(Status.FAIL, null, reason);
        }
    }
}

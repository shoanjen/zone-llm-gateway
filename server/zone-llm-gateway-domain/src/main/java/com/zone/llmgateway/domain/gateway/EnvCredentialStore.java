package com.zone.llmgateway.domain.gateway;

/**
 * 根 .env 凭据存储防腐接口（design D7）：厂商 API Key 直写工作区根 .env，
 * 失效凭据回退缓存（免重启生效）。明文不落日志/库/审计。
 */
public interface EnvCredentialStore {

    /**
     * 原子写入 envKey=value 到根 .env；输入校验失败抛 IllegalStateException。
     *
     * @param envKey 环境变量名（全大写字母/数字/下划线）
     * @param plaintext 明文密钥
     * @throws java.lang.IllegalStateException 输入校验失败或写文件 IO 失败（管理面服务层翻译为 BIZ 错误码）
     */
    void write(String envKey, String plaintext);

    /**
     * 写入后失效凭据回退缓存。
     */
    void invalidateEnvFileCache();
}

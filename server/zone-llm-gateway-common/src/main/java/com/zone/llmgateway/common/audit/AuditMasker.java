package com.zone.llmgateway.common.audit;

import java.util.regex.Pattern;

/**
 * 审计载荷掩码器（批 4，data-model §4 单点）：写入 gw_admin_audit 前对摘要 JSON 文本双层处理。
 *
 * <p>双层规则（命中即替 {@code ••••}）：
 * <ol>
 *   <li>字段名黑名单（大小写不敏感子串）：password / plaintext / secret / token / credential /
 *       keyhash / salt / apikey / envkey / cookie / authorization——键对应的字符串值整体替换；</li>
 *   <li>值形态：{@code sk-llm-}+32 位 hex 全串、bcrypt（{@code $2a/$2b/$2y$} 前缀）、
 *       ≥24 位连续 hex/base64 密钥状串——文本级替换；{@code sk-xxxx…yyyy} 掩码展示态（含省略号，
 *       全长 ≤17 字符）不受 32-hex 规则误伤，原样保留。</li>
 * </ol>
 * 超长截断：超过 {@code maxChars} 截尾并以 {@code "_truncated":true} 标记（JSON 合法性不再保证，展示用）。
 */
public final class AuditMasker {

    /** 替换标记（单值替身） */
    public static final String MASK = "••••";

    /** 字段名黑名单（大小写不敏感子串匹配的键名核心词） */
    private static final String[] BLACKLIST_KEYS = {
            "password", "plaintext", "secret", "token", "credential",
            "keyhash", "salt", "apikey", "envkey", "cookie", "authorization",
    };

    /** 键名黑名单："(...keyName...)":"值" → "...":"••••"（仅字符串值；键名子串大小写不敏感） */
    private static final Pattern KEY_VALUE_STRING = Pattern.compile(
            "(\"[^\"]*(?i:password|plaintext|secret|token|credential|keyhash|salt|apikey|envkey|cookie|authorization)[^\"]*\"\\s*:\\s*)\"[^\"]*\"");

    /** sk-llm- + 32 位 hex 全串 */
    private static final Pattern SK_FULL = Pattern.compile("sk-llm-[0-9a-fA-F]{32}");
    /** bcrypt 串（$2a/$2b/$2y$ 开头的密文形态） */
    private static final Pattern BCRYPT = Pattern.compile("\\$2[aby]\\$[./A-Za-z0-9]{20,}");
    /** ≥24 位连续 hex/base64 密钥状串（不含省略号，掩码展示态不受误伤） */
    private static final Pattern LONG_SECRETISH = Pattern.compile("[A-Za-z0-9+/]{24,}");

    private static final String TRUNCATED_MARK = ",\"_truncated\":true";
    private static final int TRUNCATED_MARK_LEN = TRUNCATED_MARK.length();

    private AuditMasker() {
    }

    /**
     * 对摘要 JSON 文本做双层掩码并按需截断。
     *
     * @param summaryJson 序列化后的载荷 JSON 文本
     * @param maxChars    截断上限（≤0 视为不限制）
     * @return 掩码+截断后的文本
     */
    public static String mask(String summaryJson, int maxChars) {
        if (summaryJson == null || summaryJson.isEmpty()) {
            return summaryJson;
        }
        String out = summaryJson;
        // 1) 字段名黑名单（字符串值整体替换）
        for (String key : BLACKLIST_KEYS) {
            out = Pattern.compile("(\"[^\"]*" + Pattern.quote(key) + "[^\"]*\"\\s*:\\s*)\"[^\"]*\"",
                    Pattern.CASE_INSENSITIVE).matcher(out).replaceAll("$1\"" + MASK + "\"");
        }
        // 1b) 数组/嵌套兜底：黑名单键命中但值非纯字符串形态的（保守：字符串值规则已覆盖主流形态）
        // 2) 值形态
        out = SK_FULL.matcher(out).replaceAll(MASK);
        out = BCRYPT.matcher(out).replaceAll(MASK);
        // 长密钥状串：先保护掩码展示态（含 … 不在字符类中，天然不命中），再替换
        out = LONG_SECRETISH.matcher(out).replaceAll(m -> {
            String s = m.group();
            // 已是掩码展示态（≤17 字符且含省略号）保留
            if (s.length() <= 17 && s.contains("…")) {
                return s;
            }
            return MASK;
        });
        // 3) 截断
        if (maxChars > 0 && out.length() > maxChars) {
            out = out.substring(0, Math.max(0, maxChars - TRUNCATED_MARK_LEN)) + TRUNCATED_MARK;
        }
        return out;
    }
}

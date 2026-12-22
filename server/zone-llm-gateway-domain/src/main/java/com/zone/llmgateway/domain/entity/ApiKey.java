package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;

/**
 * API 密钥（只存哈希；keyPrefix 为展示串：前 12 位…后 4 位）。
 * 业务规则内聚：签发归一、归属人签发后不可改（key-owner-identity spec）、
 * 路由覆盖绑定须指向启用路由、状态与有效期判定（data-plane spec R4）。
 */
@Data
public class ApiKey {

    public static final String DEFAULT_NAME = "default";
    public static final int OWNER_MAX_LEN = 64;

    private Long id;

    private Long appId;
    /**
     * 密钥级路由覆盖（NULL=跟随应用默认）
     */
    private Long routeId;
    private String name;
    /**
     * 归属人（人名/工号/邮箱前缀，签发时落定，签发后不修改）
     */
    private String owner;
    private String keyPrefix;
    private String salt;
    private String keyHash;
    /**
     * 1启用 0禁用
     */
    private Integer status;
    private LocalDateTime expireAt;
    private LocalDateTime lastUsedAt;
    private LocalDateTime createdAt;
    private String createdBy;
    /** 归属成员（NULL=系统签发/存量手填；owner 文本列保留展示） */
    private Long ownerMemberId;
    /** 签发人成员 */
    private Long issuedByMemberId;
    /** 批 3a 公平使用：每分钟调用上限（NULL/0=不设限） */
    private Integer qpmLimit;
    /** 并发上限（NULL/0=不设限） */
    private Integer concurrencyLimit;
    /** 每日 token 上限（NULL/0=不设限） */
    private Long dailyTokenQuota;

    /**
     * 签发名称归一：未传/空白兜底 default（保持旧契约，兼容 Playground 等内部调用方）。
     */
    public static String normalizeName(String name) {
        return name == null || name.isBlank() ? DEFAULT_NAME : name.trim();
    }

    /**
     * 归属人校验：可选字段，设置时 ≤64 字符（超出即违反不变式）。
     */
    public static void assertOwnerValid(String owner) {
        if (owner != null && owner.length() > OWNER_MAX_LEN) {
            throw new IllegalStateException("owner 超过 " + OWNER_MAX_LEN + " 字符");
        }
    }

    /**
     * 归属人是否已设置（已设置则不可修改——轮换归属=签发新 Key 禁用旧 Key）。
     */
    public boolean hasOwner() {
        return owner != null && !owner.isBlank();
    }

    /**
     * 补录归属人：仅当从未设置时允许（服务端强制，防 Key 借用/转让）。
     *
     * @throws IllegalStateException 已设置归属人时
     */
    public void applyOwnerIfAbsent(String owner) {
        assertOwnerValid(owner);
        if (owner == null || owner.isBlank()) {
            throw new IllegalStateException("owner 必填");
        }
        if (hasOwner()) {
            throw new IllegalStateException("归属人已设置，不可修改（轮换归属请签发新 Key 并禁用旧 Key）");
        }
        this.owner = owner;
    }

    /**
     * 绑定路由覆盖：必须指向存在且启用的路由（route-app-binding spec）。
     */
    public void bindRouteOverride(Route route) {
        if (route == null) {
            throw new IllegalStateException("route not found");
        }
        if (!route.isEnabled()) {
            throw new IllegalStateException("route not found or disabled: " + route.getId());
        }
        this.routeId = route.getId();
    }

    /**
     * 解除路由覆盖，回到跟随应用默认。
     */
    public void clearRouteOverride() {
        this.routeId = null;
    }

    public boolean isEnabled() {
        return status != null && status == 1;
    }

    public void disable() {
        this.status = 0;
    }

    public void enable() {
        this.status = 1;
    }

    /**
     * 密钥自身可用性：启用且未过期（与哈希校验解耦，data-plane R4）。
     */
    public boolean usableAt(LocalDateTime now) {
        if (!isEnabled()) {
            return false;
        }
        return expireAt == null || !expireAt.isBefore(now);
    }

    /**
     * 常量时间哈希校验：SHA-256(salt + plaintext) 对比 keyHash（与 ApiKeyManager 口径一致）。
     */
    public boolean matches(String plaintextKey) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt.getBytes(StandardCharsets.UTF_8));
            md.update(plaintextKey.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) {
                sb.append(String.format("%02x", b));
            }
            return MessageDigest.isEqual(sb.toString().getBytes(StandardCharsets.UTF_8),
                    keyHash.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }
}

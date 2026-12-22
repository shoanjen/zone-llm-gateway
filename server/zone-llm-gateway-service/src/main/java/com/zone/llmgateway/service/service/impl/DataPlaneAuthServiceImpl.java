package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.trace.TraceIds;
import com.zone.llmgateway.common.util.ApiKeyManager;
import com.zone.llmgateway.domain.GatewayErrorCode;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.gateway.CredentialGateway;
import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.service.request.DataPlaneAuthCmd;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import com.zone.llmgateway.service.service.DataPlaneAuthService;
import com.zone.middleware.log.ZoneTraceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 数据面鉴权应用服务实现（FR-03 / spec data-plane R4）：
 * trace 生成提前（成败均可归因）→ Bearer 前缀探测 → 实体可用性规则 → 应用启用校验。
 */
@Service
@RequiredArgsConstructor
public class DataPlaneAuthServiceImpl implements DataPlaneAuthService {

    private final CredentialGateway credentialGateway;

    /**
     * 校验并构建调用上下文；失败抛 GatewayException（一律携带 trace_id）。
     */
    @Override
    public PipelineContext authenticate(DataPlaneAuthCmd cmd) {
        return guard("authenticate", () -> doAuthenticate(cmd));
    }

    private PipelineContext doAuthenticate(DataPlaneAuthCmd cmd) {
        String bearerToken = cmd.bearerToken();
        String trace = TraceIds.next();
        // 业务 traceId（ULID，同平台 access 行 traceId）覆盖 Trace Filter 默认值，使日志与明细可互查；
        // 双标识经 ZoneTraceContext 门面绑定（reqId 保留 Trace Filter 生成值）；清理由 Trace Filter 出口统一完成
        ZoneTraceContext.bind(trace, ZoneTraceContext.getReqId());
        if (bearerToken == null || bearerToken.isBlank()) {
            throw new GatewayException(GatewayErrorCode.INVALID_API_KEY, "缺少有效的 Bearer 密钥", trace);
        }
        String key = bearerToken.trim();
        if (key.regionMatches(true, 0, "Bearer ", 0, 7)) {
            key = key.substring(7).trim();
        }
        if (!key.startsWith(ApiKeyManager.PREFIX)) {
            throw new GatewayException(GatewayErrorCode.INVALID_API_KEY, "缺少有效的 Bearer 密钥", trace);
        }
        var credential = credentialGateway.lookup(key)
                .orElseThrow(() -> new GatewayException(GatewayErrorCode.INVALID_API_KEY,
                        "Invalid API key provided", trace));
        if (!credential.app().isEnabled()) {
            throw new GatewayException(GatewayErrorCode.APP_DISABLED,
                    "app disabled: " + credential.app().getAppCode(), trace);
        }
        credentialGateway.touchLastUsed(credential.apiKey());
        return PipelineContext.builder()
                .traceId(trace)
                .app(credential.app())
                .apiKeyId(credential.apiKey().getId())
                .apiKeyRouteId(credential.apiKey().getRouteId())
                .ownerMemberId(credential.apiKey().getOwnerMemberId())
                .keyName(credential.apiKey().getName())
                .keyQpmLimit(credential.apiKey().getQpmLimit())
                .keyConcurrencyLimit(credential.apiKey().getConcurrencyLimit())
                .keyDailyTokenQuota(credential.apiKey().getDailyTokenQuota())
                .clientIp(cmd.clientIp())
                .alias(cmd.alias())
                .path(cmd.path())
                .startTimeMs(System.currentTimeMillis())
                .build();
    }

    /**
     * 禁用/删除密钥后显式失效缓存（配合 500ms TTL 双保险）。
     */
    @Override
    public void invalidateByHash(String saltedKeyHash) {
        guardRun("invalidateByHash", () -> doInvalidateByHash(saltedKeyHash));
    }

    private void doInvalidateByHash(String saltedKeyHash) {
        credentialGateway.invalidate(saltedKeyHash);
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }

    private void guardRun(String method, Runnable action) {
        guard(method, () -> {
            action.run();
            return null;
        });
    }
}

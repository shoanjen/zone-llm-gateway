package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.entity.Provider;
import com.zone.llmgateway.domain.gateway.EnvCredentialStore;
import com.zone.llmgateway.domain.gateway.UpstreamRegistry;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.ProviderRepository;
import com.zone.llmgateway.service.converter.ProviderConverter;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.ProviderPageReq;
import com.zone.llmgateway.service.request.ProviderReq;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.ProviderRes;
import com.zone.llmgateway.service.service.ProviderAdminService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

/**
 * 上游厂商管理用例（spec provider-management）：厂商主数据 CRUD/启停，
 * adapter 白名单取自适配器注册表 keys()；删除前做渠道引用保护。
 * code 格式 1–16 位大小写字母/数字/短横线/下划线（design D8）；apiKey 选填直写根 .env（design D7）。
 */
@Service
@RequiredArgsConstructor
public class ProviderAdminServiceImpl implements ProviderAdminService {

    /**
     * 1–16 位字母/数字/短横线/下划线（上限 = gw_channel.provider VARCHAR(16) 列宽）
     */
    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9_-]{1,16}$");

    private final ProviderRepository providerRepository;
    private final UpstreamRegistry upstreamRegistry;
    private final ProviderConverter providerConverter;
    private final EnvCredentialStore envCredentialStore;
    private final ApplicationEventPublisher events;
    /** 厂商分页：keyword 匹配显示名称/编码/适配器/base_url。 */
    public PageRes<ProviderRes> page(ProviderPageReq req) {
        return guard("page", () -> doPage(req));
    }

    private PageRes<ProviderRes> doPage(ProviderPageReq req) {
        PageResult<Provider> result = providerRepository.page(new PageQuery(req.getPage(), req.getSize(), req.getKeyword()));
        return new PageRes<>(result.records().stream().map(providerConverter::toRes).toList(), result.total());
    }
    /** 创建厂商：登记名称/适配器/API Key（明文直写根 .env 后丢弃，免重启生效）。 */
    public ProviderRes create(ProviderReq req) {
        return guard("create", () -> doCreate(req));
    }

    private ProviderRes doCreate(ProviderReq req) {
        Provider provider = validate(req, true);
        if (providerRepository.existsByCode(provider.getCode())) {
            throw new ZoneBusinessException(BusinessError.DATA_CONFLICT, "厂商 code 已存在: " + provider.getCode());
        }
        // apiKey 先写根 .env（失败则不落库，不留半成品）
        writeApiKey(req, null);
        provider.setId(null);
        if (provider.getStatus() == null) {
            provider.setStatus(1);
        }
        providerRepository.save(provider);
        invalidateConfig();
        return providerConverter.toRes(provider);
    }
    /** 更新厂商：修改名称/适配器/换绑 API Key（响应不含 apiKey）。 */
    public ProviderRes update(ProviderReq req) {
        return guard("update", () -> doUpdate(req));
    }

    private ProviderRes doUpdate(ProviderReq req) {
        Provider old = providerRepository.requireById(req.getId() == null ? null : req.getId());
        Provider patch = validate(req, false);
        if (patch.getCode() != null && !patch.getCode().equals(old.getCode())
                && providerRepository.existsByCode(patch.getCode())) {
            throw new ZoneBusinessException(BusinessError.DATA_CONFLICT, "厂商 code 已存在: " + patch.getCode());
        }
        writeApiKey(req, old.getEnvKey());
        patch.setId(req.getId());
        // 未提供的字段保持原值（部分更新语义）；避免仅提交 apiKey 等场景下空 SET 子句（MyBatis-Plus 已知坑）
        if (patch.getCode() == null) patch.setCode(old.getCode());
        if (patch.getDisplayName() == null) patch.setDisplayName(old.getDisplayName());
        if (patch.getAdapter() == null) patch.setAdapter(old.getAdapter());
        if (patch.getBaseUrl() == null) patch.setBaseUrl(old.getBaseUrl());
        if (patch.getEnvKey() == null) patch.setEnvKey(old.getEnvKey());
        if (patch.getStatus() == null) patch.setStatus(old.getStatus());
        if (patch.getRemark() == null) patch.setRemark(old.getRemark());
        providerRepository.update(patch);
        invalidateConfig();
        return providerConverter.toRes(providerRepository.requireById(req.getId()));
    }
    /** 删除厂商：被渠道引用时不可删（先解除渠道引用）。 */
    public DeletedRes delete(IdReq req) {
        return guard("delete", () -> doDelete(req));
    }

    private DeletedRes doDelete(IdReq req) {
        Provider old = providerRepository.requireById(req.getId());
        long refs = providerRepository.countChannelRefs(old.getCode());
        if (refs > 0) {
            throw new ZoneBusinessException(BusinessError.DATA_CONFLICT,
                    "厂商已被 " + refs + " 个渠道引用，无法删除: " + old.getCode());
        }
        providerRepository.deleteById(req.getId());
        invalidateConfig();
        return new DeletedRes(old.getId(), "provider");
    }

    private Provider validate(ProviderReq req, boolean isCreate) {
        if (isCreate && (req.getCode() == null || req.getCode().isBlank())) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "厂商 code 不能为空");
        }
        if (req.getCode() != null && !req.getCode().isBlank() && !CODE.matcher(req.getCode().trim()).matches()) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID,
                    "code 须为 1–16 位字母/数字/短横线/下划线（不限大小写）: " + req.getCode());
        }
        if (isCreate && (req.getDisplayName() == null || req.getDisplayName().isBlank())) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "厂商显示名不能为空");
        }
        if (req.getAdapter() != null) {
            validateAdapter(req.getAdapter());
        } else if (isCreate) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "adapter 不能为空");
        }
        Provider p = new Provider();
        p.setCode(req.getCode() == null || req.getCode().isBlank() ? null : req.getCode().trim());
        p.setDisplayName(req.getDisplayName());
        p.setAdapter(req.getAdapter());
        p.setBaseUrl(req.getBaseUrl());
        p.setEnvKey(req.getEnvKey());
        p.setStatus(req.getStatus());
        p.setRemark(req.getRemark());
        return p;
    }

    private void writeApiKey(ProviderReq req, String fallbackEnvKey) {
        if (req.getApiKey() == null || req.getApiKey().isBlank()) {
            return;
        }
        String envKey = req.getEnvKey() != null && !req.getEnvKey().isBlank()
                ? req.getEnvKey().trim()
                : (fallbackEnvKey != null && !fallbackEnvKey.isBlank() ? fallbackEnvKey.trim() : null);
        if (envKey == null) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "填写 API Key 时必须提供环境变量名 envKey");
        }
        envCredentialStore.write(envKey, req.getApiKey().trim());
        envCredentialStore.invalidateEnvFileCache();
        ZoneLog.info("ProviderAdminService", "writeApiKey", "厂商 API Key 已写入根 .env 变量 {}（明文不落日志/库/审计）", envKey);
    }

    private void validateAdapter(String adapter) {
        if (adapter == null || adapter.isBlank()) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "adapter 不能为空");
        }
        if (!upstreamRegistry.keys().contains(adapter)) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID,
                    "未知 adapter 类型: " + adapter + "，可选: " + upstreamRegistry.keys());
        }
    }

    private void invalidateConfig() {
        events.publishEvent(new com.zone.llmgateway.domain.event.ConfigInvalidated());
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

package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.util.AesGcm;
import com.zone.llmgateway.domain.entity.Channel;
import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.domain.gateway.ChannelCredentialResolver;
import com.zone.llmgateway.domain.gateway.LlmUpstream;
import com.zone.llmgateway.domain.gateway.UpstreamRegistry;
import com.zone.llmgateway.domain.repository.ChannelRepository;
import com.zone.llmgateway.domain.repository.ModelRepository;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.valueobject.UpstreamCall;
import com.zone.llmgateway.domain.valueobject.UpstreamResult;
import com.zone.llmgateway.service.converter.ChannelConverter;
import com.zone.llmgateway.service.request.*;
import com.zone.llmgateway.service.response.ChannelRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.ModelRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.ProbeRes;
import com.zone.llmgateway.service.service.ChannelAdminService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 渠道与模型管理用例（FR-05/06、FR-25 / spec admin-api R3）：CRUD/克隆/批量探测；
 * 凭据 ENV_REF 只存变量名，ENCRYPTED 密文永不回读明文。
 */
@Service
@RequiredArgsConstructor
public class ChannelAdminServiceImpl implements ChannelAdminService {

    private final ChannelRepository channelRepository;
    private final ModelRepository modelRepository;
    private final ChannelCredentialResolver credentialResolver;
    private final UpstreamRegistry upstreamRegistry;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactionTemplate;
    private final ChannelConverter channelConverter;

    // ---- 渠道 ----

    /**
     * ENCRYPTED 明文 → AES-GCM 密文（主密钥与环境变量解析逻辑一致）。
     */
    private static String encrypt(String plain) {
        javax.crypto.SecretKey master = AesGcm.resolveMasterKey(System.getenv(AesGcm.MASTER_KEY_ENV));
        return AesGcm.encrypt(plain, master);
    }

    /**
     * 分页渠道列表（keyword 检索含模型名命中的渠道——模型检索在 infra 关键字语义中扩展）。
     */
    public PageRes<ChannelRes> page(ChannelPageReq req) {
        return guard("page", () -> doPage(req));
    }

    private PageRes<ChannelRes> doPage(ChannelPageReq req) {
        PageResult<Channel> result = channelRepository.page(new PageQuery(req.getPage(), req.getSize(), req.getKeyword()));
        Map<Long, Long> counts = modelRepository.countByChannel();
        List<ChannelRes> records = new ArrayList<>();
        for (Channel ch : result.records()) {
            records.add(toView(ch, counts.getOrDefault(ch.getId(), 0L)));
        }
        return new PageRes<>(records, result.total());
    }

    private ChannelRes toView(Channel ch, long modelCount) {
        return channelConverter.toRes(ch, maskedCredential(ch), effectiveStatus(ch), modelCount);
    }

    /** 单渠道模型计数（create/update/clone 响应回显「模型 N」列）。 */
    private long countOf(Long channelId) {
        return modelRepository.countByChannelId(channelId);
    }

    /**
     * 创建渠道（credentialPlain 明文仅入参，加密落 credentialCipher，永不回读）。
     */
    public ChannelRes create(ChannelUpsertReq req) {
        return guard("create", () -> doCreate(req));
    }

    private ChannelRes doCreate(ChannelUpsertReq req) {
        Channel ch = req.toChannel();
        if (channelRepository.existsByCode(ch.getCode())) {
            throw new ZoneBusinessException(BusinessError.DATA_CONFLICT, "渠道 code 已存在: " + ch.getCode());
        }
        applyCredential(ch, req.getCredentialPlain());
        ch.setId(null);
        if (ch.getStatus() == null) {
            ch.setStatus(1);
        }
        channelRepository.save(ch);
        invalidateConfig();
        return toView(ch, countOf(ch.getId()));
    }
    /** 更新渠道：修改连接与凭据信息（免重启换 key 走 ENV_REF/根 .env）。 */
    public ChannelRes update(ChannelUpsertReq req) {
        return guard("update", () -> doUpdate(req));
    }

    private ChannelRes doUpdate(ChannelUpsertReq req) {
        Channel patch = req.toChannel();
        Channel old = channelRepository.requireById(req.getId());
        patch.setId(req.getId());
        patch.setCode(null); // code 不可改
        // ENCRYPTED 模式：提供新明文则加密替换密文（轮换凭据）；未提供保持原密文
        String mode = patch.getCredentialMode() == null ? old.getCredentialMode() : patch.getCredentialMode();
        if ("ENCRYPTED".equals(mode) && req.getCredentialPlain() != null && !req.getCredentialPlain().isBlank()) {
            patch.setCredentialCipher(encrypt(req.getCredentialPlain()));
        } else {
            patch.setCredentialCipher(old.getCredentialCipher());
        }
        channelRepository.update(patch);
        invalidateConfig();
        return toView(channelRepository.requireById(req.getId()), countOf(req.getId()));
    }
    /** 删除渠道：候选链引用须先解除。 */
    public DeletedRes delete(IdReq req) {
        return guard("delete", () -> doDelete(req));
    }

    private DeletedRes doDelete(IdReq req) {
        Channel old = channelRepository.requireById(req.getId());
        transactionTemplate.executeWithoutResult(tx -> {
            channelRepository.deleteById(req.getId());
            modelRepository.deleteByChannel(req.getId());
        });
        invalidateConfig(); // 事务提交后发布
        return new DeletedRes(req.getId(), "channel");
    }

    /**
     * 克隆（FR-25）：复制除凭据外配置，新渠道默认停用。
     */
    public ChannelRes clone(IdReq req) {
        return guard("clone", () -> doClone(req));
    }

    private ChannelRes doClone(IdReq req) {
        Channel src = channelRepository.requireById(req.getId());
        Channel copy = new Channel();
        copy.setCode(src.getCode() + "-copy");
        copy.setName(src.getName() + " 副本");
        copy.setProvider(src.getProvider());
        copy.setBaseUrl(src.getBaseUrl());
        copy.setTimeoutMs(src.getTimeoutMs());
        copy.setCredentialMode(src.getCredentialMode());
        copy.setCredentialRef(src.getCredentialRef());
        copy.setCredentialCipher(null); // 密文不复制
        copy.setStatus(0);
        copy.setExtra(src.getExtra());
        if (channelRepository.existsByCode(copy.getCode())) {
            copy.setCode(src.getCode() + "-copy-" + System.currentTimeMillis() % 10000);
        }
        channelRepository.save(copy);
        // 模型一并复制
        for (Model m : modelRepository.findByChannel(req.getId())) {
            Model nm = new Model();
            nm.setChannelId(copy.getId());
            nm.setModelName(m.getModelName());
            nm.setCapability(m.getCapability());
            nm.setContextLength(m.getContextLength());
            nm.setPriceIn(m.getPriceIn());
            nm.setPriceOut(m.getPriceOut());
            nm.setStatus(m.getStatus());
            nm.setRemark(m.getRemark());
            modelRepository.save(nm);
        }
        invalidateConfig();
        return toView(copy, countOf(copy.getId()));
    }

    // ---- 渠道模型 ----

    /**
     * 批量健康探测（FR-16 / FR-25）：并发度低，顺序执行即可。
     */
    public List<ProbeRes> probeBatch(ProbeReq req) {
        return guard("probeBatch", () -> doProbeBatch(req));
    }

    private List<ProbeRes> doProbeBatch(ProbeReq req) {
        List<Long> targets = (req.getIds() == null || req.getIds().isEmpty())
                ? channelRepository.findAll().stream().map(Channel::getId).toList()
                : req.getIds();
        List<ProbeRes> out = new ArrayList<>();
        for (Long id : targets) {
            out.add(probe(id));
        }
        return out;
    }
    /** 渠道模型列表：指定渠道可用模型与单价投影。 */
    public List<ModelRes> models(Long channelId) {
        return guard("models", () -> doModels(channelId));
    }

    private List<ModelRes> doModels(Long channelId) {
        return modelRepository.findByChannel(channelId).stream()
                .map(channelConverter::toModelRes).toList();
    }
    /** 模型分页：模型工作台数据源（keyword 模型名模糊、capability 精确过滤）。 */
    public PageRes<ModelRes> pageModels(ModelsPageReq req) {
        return guard("pageModels", () -> doPageModels(req));
    }

    private PageRes<ModelRes> doPageModels(ModelsPageReq req) {
        channelRepository.requireById(req.getChannelId());
        PageResult<Model> result = modelRepository.pageByChannel(new ModelRepository.ModelPageQuery(
                req.getChannelId(), req.getPage(), req.getSize(), req.getKeyword(), req.getCapability()));
        List<ModelRes> records = result.records().stream().map(channelConverter::toModelRes).toList();
        return new PageRes<>(records, result.total());
    }
    /** 创建渠道模型：登记模型名/能力/进出单价（元/百万 tokens）。 */
    public ModelRes createModel(ModelUpsertReq req) {
        return guard("createModel", () -> doCreateModel(req));
    }

    private ModelRes doCreateModel(ModelUpsertReq req) {
        channelRepository.requireById(req.getChannelId());
        Model model = req.toModel();
        model.setId(null);
        model.setChannelId(req.getChannelId());
        if (model.getStatus() == null) {
            model.setStatus(1);
        }
        modelRepository.save(model);
        invalidateConfig();
        return channelConverter.toModelRes(model);
    }
    /** 更新渠道模型：修改能力与单价（计量按事件时刻快照，调价不追溯）。 */
    public ModelRes updateModel(ModelUpsertReq req) {
        return guard("updateModel", () -> doUpdateModel(req));
    }

    private ModelRes doUpdateModel(ModelUpsertReq req) {
        Model old = modelRepository.requireById(req.getId());
        Model patch = req.toModel();
        patch.setId(req.getId());
        patch.setChannelId(null);
        modelRepository.update(patch);
        invalidateConfig();
        return channelConverter.toModelRes(modelRepository.requireById(req.getId()));
    }

    // ---- 内部 ----
    /** 删除渠道模型：候选链引用须先解除（历史统计不受影响）。 */
    public DeletedRes deleteModel(IdReq req) {
        return guard("deleteModel", () -> doDeleteModel(req));
    }

    private DeletedRes doDeleteModel(IdReq req) {
        Model old = modelRepository.requireById(req.getId());
        modelRepository.deleteById(req.getId());
        invalidateConfig();
        return new DeletedRes(old.getId(), "model");
    }

    private ProbeRes probe(Long id) {
        Channel ch = channelRepository.requireById(id);
        long start = System.currentTimeMillis();
        var provider = java.util.Optional.<com.zone.llmgateway.domain.entity.Provider>empty();
        // 适配器解析：渠道 provider → 适配器（注册表直查，厂商记录校验经快照可选）
        LlmUpstream adapter = upstreamRegistry.get(providerOf(ch)).orElse(null);
        if (adapter == null) {
            return new ProbeRes(id, ch.getCode(), false, "未知厂商: " + ch.getProvider(), null);
        }
        var cred = credentialResolver.resolve(ch.getCredentialMode(), ch.getCredentialRef(), ch.getCredentialCipher());
        if (cred.status() != ChannelCredentialResolver.Status.OK) {
            return new ProbeRes(id, ch.getCode(), false, cred.reason(), null);
        }
        com.alibaba.fastjson2.JSONObject body = new com.alibaba.fastjson2.JSONObject()
                .fluentPut("model", firstModelName(id))
                .fluentPut("messages", List.of(Map.of("role", "user", "content", "ping")))
                .fluentPut("max_tokens", 1);
        try {
            UpstreamResult r = adapter.complete(UpstreamCall.builder()
                    .provider(ch.getProvider())
                    .channelId(id)
                    .channelCode(ch.getCode())
                    .model(body.getString("model"))
                    .baseUrl(ch.getBaseUrl())
                    .apiKey(cred.apiKey())
                    .body(body)
                    .connectTimeoutMs(5000)
                    .responseTimeoutMs(15000)
                    .streamIdleTimeoutMs(15000)
                    .build());
            return new ProbeRes(id, ch.getCode(), r.getHttpStatus() == 200, null,
                    System.currentTimeMillis() - start);
        } catch (Exception e) {
            return new ProbeRes(id, ch.getCode(), false, e.getMessage(),
                    System.currentTimeMillis() - start);
        }
    }

    private String providerOf(Channel ch) {
        // 旧逻辑经 ProviderResolver（快照厂商记录→adapter）；探测只需 adapter 存在性
        return ch.getProvider();
    }

    private String firstModelName(Long channelId) {
        return modelRepository.findByChannel(channelId).stream()
                .filter(Model::isEnabled)
                .findFirst()
                .map(Model::getModelName)
                .orElse("gpt-3.5-turbo");
    }

    private int effectiveStatus(Channel ch) {
        if (ch.getStatus() == null || ch.getStatus() == 0) {
            return 0;
        }
        if (upstreamRegistry.get(ch.getProvider()).isEmpty()) {
            return 2; // 未知厂商/适配器未注册 → 待配置
        }
        ChannelCredentialResolver.Resolved r = credentialResolver.resolve(
                ch.getCredentialMode(), ch.getCredentialRef(), ch.getCredentialCipher());
        return r.status() == ChannelCredentialResolver.Status.OK ? 1 : 2;
    }

    private String maskedCredential(Channel ch) {
        if ("ENV_REF".equals(ch.getCredentialMode())) {
            return "env:" + ch.getCredentialRef();
        }
        if ("ENCRYPTED".equals(ch.getCredentialMode())) {
            return "encrypted(aes-gcm)";
        }
        return "-";
    }

    private void applyCredential(Channel ch, String credentialPlain) {
        if ("ENCRYPTED".equals(ch.getCredentialMode())) {
            if (credentialPlain == null || credentialPlain.isBlank()) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "ENCRYPTED 渠道必须提供凭据明文");
            }
            ch.setCredentialCipher(encrypt(credentialPlain));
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

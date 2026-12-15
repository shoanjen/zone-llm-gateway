package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.service.request.AppUpsertReq;
import com.zone.llmgateway.service.service.AppAdminService;
import com.zone.llmgateway.service.service.PlaygroundSeedAppService;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.function.Supplier;

/**
 * Playground 虚拟应用基础种子实现：走既有 AppAdminService 创建（校验/副作用与手工创建一致），
 * 限额四项留空 = 配额不限额、限流回落全局默认（实体与治理层对 null 的既有语义）。
 */
@Service
@RequiredArgsConstructor
public class PlaygroundSeedAppServiceImpl implements PlaygroundSeedAppService {

    /** 种子应用固定展示名（应用编码取配置 llm-gateway.playground.app-code）。 */
    private static final String SEED_NAME = "Playground 调试台";

    private final AppAdminService appAdminService;
    private final AppRepository appRepository;
    private final GatewayProperties props;

    @Override
    public boolean ensurePlaygroundApp() {
        return guard("ensurePlaygroundApp", () -> doEnsurePlaygroundApp());
    }

    private boolean doEnsurePlaygroundApp() {
        String appCode = props.getPlayground().getAppCode();
        if (appRepository.existsByAppCode(appCode)) {
            return false;
        }
        AppUpsertReq req = new AppUpsertReq();
        req.setAppCode(appCode);
        req.setName(SEED_NAME);
        req.setStatus(1);
        appAdminService.create(req);
        ZoneLog.info("PlaygroundSeedAppService", "ensurePlaygroundApp", "Playground 虚拟应用缺失，已补建: {}", appCode);
        return true;
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }
}

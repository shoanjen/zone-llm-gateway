package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.repository.*;
import com.zone.llmgateway.service.converter.RouteConverter;
import com.zone.llmgateway.service.manager.AuditContext;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.RoutePageReq;
import com.zone.llmgateway.service.request.RouteTargetsReq;
import com.zone.llmgateway.service.request.RouteUpsertReq;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.RouteRes;
import com.zone.llmgateway.service.response.RouteTargetRes;
import com.zone.llmgateway.service.service.RouteAdminService;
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

/**
 * 路由管理用例（FR-07 / spec admin-api R4）：别名 CRUD + 整链编辑。
 * 保存后热生效：发布配置失效事件（infrastructure 监听清 ConfigSnapshot 缓存）。
 * 事务约定（对齐模板 §7.9）：写路径编程式 TransactionTemplate，事件在事务提交后发布。
 */
@Service
@RequiredArgsConstructor
public class RouteAdminServiceImpl implements RouteAdminService {

    private final RouteRepository routeRepository;
    private final AppRepository appRepository;
    private final ApiKeyRepository apiKeyRepository;
    private final AuditContext auditContext;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactionTemplate;
    private final RouteConverter routeConverter;

    /**
     * 分页路由列表（keyword 模糊匹配 name/alias/remark），仅对当前页装配候选链。
     */
    public PageRes<RouteRes> page(RoutePageReq req) {
        return guard("page", () -> doPage(req));
    }

    private PageRes<RouteRes> doPage(RoutePageReq req) {
        PageResult<Route> result = routeRepository.page(new PageQuery(req.getPage(), req.getSize(), req.getKeyword()));
        List<RouteRes> records = new ArrayList<>();
        for (Route route : result.records()) {
            List<RouteTargetRes> targets = routeRepository.targetsOf(route.getId()).stream()
                    .map(routeConverter::toTargetRes).toList();
            records.add(routeConverter.toRes(route, targets,
                    routeRepository.countAppRefs(route.getId()) + routeRepository.countKeyRefs(route.getId())));
        }
        return new PageRes<>(records, result.total());
    }

    public RouteRes create(RouteUpsertReq req) {
        return guard("create", () -> doCreate(req));
    }

    private RouteRes doCreate(RouteUpsertReq req) {
        if (routeRepository.existsByAlias(req.getAlias())) {
            throw new ZoneBusinessException(BusinessError.DATA_CONFLICT, "别名已存在: " + req.getAlias());
        }
        Route route = new Route();
        route.setAlias(req.getAlias());
        route.setName(req.getName());
        route.setMaxFailover(req.getMaxFailover());
        route.setStatus(req.getStatus());
        route.setRemark(req.getRemark());
        route.setId(null);
        route.setName(Route.normalizeName(route.getName(), route.getAlias()));
        if (route.getStatus() == null) {
            route.setStatus(1);
        }
        if (route.getMaxFailover() == null) {
            route.setMaxFailover(3);
        }
        Route saved = routeRepository.save(route);
        invalidateConfig();
        return routeConverter.toRes(saved, List.of(), 0L);
    }

    public RouteRes update(RouteUpsertReq req) {
        return guard("update", () -> doUpdate(req));
    }

    private RouteRes doUpdate(RouteUpsertReq req) {
        Route old = routeRepository.requireById(req.getId());
        auditContext.holdBefore(old);
        Route patch = new Route();
        patch.setId(req.getId());
        patch.setName(req.getName());
        patch.setMaxFailover(req.getMaxFailover());
        patch.setStatus(req.getStatus());
        patch.setRemark(req.getRemark());
        patch.setAlias(null); // alias 不可改（改别名=新路由）
        routeRepository.updateById(patch);
        invalidateConfig();
        return routeConverter.toRes(routeRepository.requireById(req.getId()), null, null);
    }

    /**
     * 整链编辑：以提交的 targets 全量替换候选（排序/权重/degraded/启停）。
     */
    public List<RouteTargetRes> saveTargets(RouteTargetsReq req) {
        return guard("saveTargets", () -> doSaveTargets(req));
    }

    private List<RouteTargetRes> doSaveTargets(RouteTargetsReq req) {
        Route old = routeRepository.requireById(req.getRouteId());
        auditContext.holdBefore(old);
        List<RouteTargetRes> saved = transactionTemplate.execute(tx -> routeRepository
                .replaceTargets(req.getRouteId(), req.toTargets()).stream()
                .map(routeConverter::toTargetRes).toList());
        invalidateConfig(); // 事务提交后发布
        return saved;
    }

    public DeletedRes delete(IdReq req) {
        return guard("delete", () -> doDelete(req));
    }

    private DeletedRes doDelete(IdReq req) {
        Route old = routeRepository.requireById(req.getId());
        auditContext.holdBefore(old);
        transactionTemplate.executeWithoutResult(tx -> routeRepository.deleteWithUnbind(req.getId()));
        invalidateConfig(); // 事务提交后发布
        return new DeletedRes(old.getId(), "route");
    }

    /**
     * 配置热生效（≤5s TTL 兜底 + 主动失效）。
     */
    public void invalidateConfig() {
        guardRun("invalidateConfig", () -> doInvalidateConfig());
    }

    private void doInvalidateConfig() {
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

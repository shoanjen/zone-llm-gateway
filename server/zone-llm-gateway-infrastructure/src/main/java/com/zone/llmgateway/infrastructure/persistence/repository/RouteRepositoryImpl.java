package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.Route;
import com.zone.llmgateway.domain.entity.RouteTarget;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.RouteRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApiKeyDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAppDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRouteDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRouteTargetDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwApiKeyMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAppMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwRouteMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwRouteTargetMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwRouteTargetTranslator;
import com.zone.llmgateway.infrastructure.persistence.translator.GwRouteTranslator;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RouteRepositoryImpl implements RouteRepository {

    private final GwRouteMapper routeMapper;
    private final GwRouteTargetMapper targetMapper;
    private final GwAppMapper appMapper;
    private final GwApiKeyMapper apiKeyMapper;

    @Override
    public PageResult<Route> page(PageQuery q) {
        String kw = q.keyword() == null ? "" : q.keyword().trim();
        LambdaQueryWrapper<GwRouteDO> qw = new LambdaQueryWrapper<GwRouteDO>()
                .and(!kw.isEmpty(), w -> w.like(GwRouteDO::getName, kw).or().like(GwRouteDO::getAlias, kw).or().like(GwRouteDO::getRemark, kw))
                .orderByAsc(GwRouteDO::getId);
        Page<GwRouteDO> p = routeMapper.selectPage(new Page<>(q.page(), Math.min(q.size(), 500)), qw);
        List<Route> records = p.getRecords().stream().map(GwRouteTranslator::toEntity).toList();
        return new PageResult<>(records, p.getTotal());
    }

    @Override
    public List<Route> findByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return routeMapper.selectList(new LambdaQueryWrapper<GwRouteDO>().in(GwRouteDO::getId, ids)).stream()
                .map(GwRouteTranslator::toEntity)
                .toList();
    }

    @Override
    public List<RouteTarget> targetsOf(Long routeId) {
        return targetMapper.selectList(new LambdaQueryWrapper<GwRouteTargetDO>()
                        .eq(GwRouteTargetDO::getRouteId, routeId)
                        .orderByAsc(GwRouteTargetDO::getPriority)).stream()
                .map(GwRouteTargetTranslator::toEntity)
                .toList();
    }

    @Override
    public long countAppRefs(Long routeId) {
        return appMapper.selectCount(new LambdaQueryWrapper<GwAppDO>().eq(GwAppDO::getDefaultRouteId, routeId));
    }

    @Override
    public long countKeyRefs(Long routeId) {
        return apiKeyMapper.selectCount(new LambdaQueryWrapper<GwApiKeyDO>().eq(GwApiKeyDO::getRouteId, routeId));
    }

    @Override
    public Route requireById(Long id) {
        Route r = GwRouteTranslator.toEntity(routeMapper.selectById(id));
        if (r == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "路由不存在");
        }
        return r;
    }

    @Override
    public boolean existsByAlias(String alias) {
        return routeMapper.selectCount(new LambdaQueryWrapper<GwRouteDO>().eq(GwRouteDO::getAlias, alias)) > 0;
    }

    @Override
    public Route save(Route route) {
        GwRouteDO do_ = GwRouteTranslator.toDo(route);
        routeMapper.insert(do_);
        route.setId(do_.getId()); // 自增 id 回写实体（审计 resourceId/前端 create 返回依赖）
        return route;
    }

    @Override
    public Route updateById(Route patch) {
        routeMapper.updateById(GwRouteTranslator.toDo(patch));
        return GwRouteTranslator.toEntity(routeMapper.selectById(patch.getId()));
    }

    @Override
    // 事务边界在应用层（RouteAdminService，编程式 TransactionTemplate）：本方法仅在其事务内被调用
    public List<RouteTarget> replaceTargets(Long routeId, List<RouteTarget> submitted) {
        targetMapper.delete(new LambdaQueryWrapper<GwRouteTargetDO>().eq(GwRouteTargetDO::getRouteId, routeId));
        int seq = 0;
        for (RouteTarget t : submitted) {
            GwRouteTargetDO row = GwRouteTargetTranslator.toDo(t);
            row.setRouteId(routeId);
            row.setPriority(t.getPriority() != null ? t.getPriority() : (seq + 1) * 100);
            row.setWeight(t.getWeight() != null && t.getWeight() > 0 ? t.getWeight() : 100);
            row.setDegraded(t.getDegraded() != null && t.getDegraded() == 1 ? 1 : 0);
            row.setEnabled(1);
            targetMapper.insert(row);
            seq++;
        }
        return targetsOf(routeId);
    }

    @Override
    // 事务边界在应用层（RouteAdminService，编程式 TransactionTemplate）：本方法仅在其事务内被调用
    public void deleteWithUnbind(Long routeId) {
        // 清空引用（route-app-binding spec R4）：应用默认路由与 Key 路由覆盖置空
        appMapper.update(null, new LambdaUpdateWrapper<GwAppDO>()
                .eq(GwAppDO::getDefaultRouteId, routeId)
                .set(GwAppDO::getDefaultRouteId, null));
        apiKeyMapper.update(null, new LambdaUpdateWrapper<GwApiKeyDO>()
                .eq(GwApiKeyDO::getRouteId, routeId)
                .set(GwApiKeyDO::getRouteId, null));
        routeMapper.deleteById(routeId);
        targetMapper.delete(new LambdaQueryWrapper<GwRouteTargetDO>().eq(GwRouteTargetDO::getRouteId, routeId));
    }
}

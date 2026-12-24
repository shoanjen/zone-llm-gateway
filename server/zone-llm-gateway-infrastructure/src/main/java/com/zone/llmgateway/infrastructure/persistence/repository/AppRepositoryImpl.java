package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAppDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAppMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwAppTranslator;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AppRepositoryImpl implements AppRepository {

    private final GwAppMapper mapper;

    @Override
    public App findById(Long id) {
        return GwAppTranslator.toEntity(mapper.selectById(id));
    }

    @Override
    public App requireById(Long id) {
        App app = findById(id);
        if (app == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "应用不存在");
        }
        return app;
    }

    @Override
    public PageResult<App> page(PageQuery q) {
        String kw = q.keyword() == null ? "" : q.keyword().trim();
        LambdaQueryWrapper<GwAppDO> qw = new LambdaQueryWrapper<GwAppDO>()
                .and(!kw.isEmpty(), w -> w.like(GwAppDO::getName, kw).or().like(GwAppDO::getAppCode, kw))
                .orderByAsc(GwAppDO::getId);
        Page<GwAppDO> p = mapper.selectPage(new Page<>(q.page(), Math.min(q.size(), TeamRepositoryImpl.PAGE_SIZE_CLAMP)), qw);
        List<App> records = p.getRecords().stream().map(GwAppTranslator::toEntity).toList();
        return new PageResult<>(records, p.getTotal());
    }

    @Override
    public List<App> findAll() {
        return mapper.selectList(null).stream().map(GwAppTranslator::toEntity).toList();
    }

    @Override
    public boolean existsByAppCode(String appCode) {
        return mapper.selectCount(new LambdaQueryWrapper<GwAppDO>().eq(GwAppDO::getAppCode, appCode)) > 0;
    }

    @Override
    public void save(App app) {
        GwAppDO do_ = GwAppTranslator.toDo(app);
        mapper.insert(do_);
        app.setId(do_.getId());
    }

    @Override
    public void update(App patch) {
        mapper.updateById(GwAppTranslator.toDo(patch));
    }

    @Override
    public void deleteById(Long id) {
        mapper.deleteById(id);
    }

    @Override
    public void setDefaultRoute(Long id, Long routeId) {
        mapper.update(null, new LambdaUpdateWrapper<GwAppDO>()
                .eq(GwAppDO::getId, id)
                .set(GwAppDO::getDefaultRouteId, routeId));
    }

    @Override
    public void setQuota(Long id, String field, java.math.BigDecimal desired) {
        var uw = new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<GwAppDO>()
                .eq(GwAppDO::getId, id);
        switch (field) {
            case "MONTHLY_QUOTA" -> uw.set(GwAppDO::getMonthlyTokenQuota, desired == null ? null : desired.longValue());
            case "DAILY_QUOTA" -> uw.set(GwAppDO::getDailyTokenQuota, desired == null ? null : desired.longValue());
            case "BUDGET" -> uw.set(GwAppDO::getBudgetLimit, desired);
            default -> throw new IllegalArgumentException("未知提额字段: " + field);
        }
        mapper.update(null, uw);
    }

    @Override
    public void setApprovalPolicy(Long id, Integer keyIssue, Integer quotaIncrease) {
        mapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<GwAppDO>()
                .eq(GwAppDO::getId, id)
                .set(GwAppDO::getApprovalKeyIssue, keyIssue)
                .set(GwAppDO::getApprovalQuotaIncrease, quotaIncrease));
    }

    @Override
    public void setBudget(Long id, java.math.BigDecimal limit, Integer alertPct, Integer hardStop) {
        mapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<GwAppDO>()
                .eq(GwAppDO::getId, id)
                .set(GwAppDO::getBudgetLimit, limit)
                .set(GwAppDO::getBudgetAlertPct, alertPct)
                .set(GwAppDO::getBudgetHardStop, hardStop));
    }

    @Override
    public long countByTeam(long teamId) {
        return mapper.selectCount(new LambdaQueryWrapper<GwAppDO>().eq(GwAppDO::getTeamId, teamId));
    }

    @Override
    public java.util.Map<Long, Long> countByTeamGrouped() {
        return mapper.selectList(new LambdaQueryWrapper<GwAppDO>().isNotNull(GwAppDO::getTeamId)).stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        GwAppDO::getTeamId, java.util.stream.Collectors.counting()));
    }

    @Override
    public List<App> listEnabledByTeamIds(java.util.Collection<Long> teamIds) {
        if (teamIds == null || teamIds.isEmpty()) {
            return List.of();
        }
        return mapper.selectList(new LambdaQueryWrapper<GwAppDO>()
                .in(GwAppDO::getTeamId, teamIds)
                .eq(GwAppDO::getStatus, 1)
                .orderByAsc(GwAppDO::getId)).stream().map(GwAppTranslator::toEntity).toList();
    }

    @Override
    public List<App> findByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return mapper.selectBatchIds(ids).stream().map(GwAppTranslator::toEntity).toList();
    }
}

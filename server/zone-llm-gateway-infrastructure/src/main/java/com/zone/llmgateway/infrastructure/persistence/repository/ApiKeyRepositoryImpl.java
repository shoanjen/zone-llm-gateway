package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApiKeyDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAppMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwApiKeyMapper;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAppDO;
import com.zone.llmgateway.infrastructure.persistence.translator.GwApiKeyTranslator;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ApiKeyRepositoryImpl implements ApiKeyRepository {

    @Override
    public void setLimits(Long id, Integer qpmLimit, Integer concurrencyLimit, Long dailyTokenQuota) {
        mapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<GwApiKeyDO>()
                .eq(GwApiKeyDO::getId, id)
                .set(GwApiKeyDO::getQpmLimit, qpmLimit)
                .set(GwApiKeyDO::getConcurrencyLimit, concurrencyLimit)
                .set(GwApiKeyDO::getDailyTokenQuota, dailyTokenQuota));
    }


    private final GwApiKeyMapper mapper;
    private final GwAppMapper appMapper;

        @Override
    public List<ApiKey> findByIds(java.util.Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return mapper.selectBatchIds(ids).stream().map(GwApiKeyTranslator::toEntity).toList();
    }

    @Override
    public Optional<ApiKey> findById(Long id) {
        return Optional.ofNullable(GwApiKeyTranslator.toEntity(mapper.selectById(id)));
    }

    @Override
    public ApiKey requireById(Long id) {
        return findById(id).orElseThrow(() -> new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "密钥不存在"));
    }

    @Override
    public List<ApiKey> findByApp(Long appId) {
        return mapper.selectList(new LambdaQueryWrapper<GwApiKeyDO>().eq(GwApiKeyDO::getAppId, appId)).stream()
                .map(GwApiKeyTranslator::toEntity).toList();
    }

    @Override
    public Optional<ApiKey> findFirstEnabledByApp(Long appId) {
        return mapper.selectList(new LambdaQueryWrapper<GwApiKeyDO>()
                .eq(GwApiKeyDO::getAppId, appId).eq(GwApiKeyDO::getStatus, 1)
                .last("limit 1")).stream().map(GwApiKeyTranslator::toEntity).findFirst();
    }

    @Override
    public PageResult<ApiKey> pageByApp(KeyPageQuery q) {
        String kw = q.keyword() == null ? "" : q.keyword().trim();
        LambdaQueryWrapper<GwApiKeyDO> qw = new LambdaQueryWrapper<GwApiKeyDO>()
                .eq(GwApiKeyDO::getAppId, q.appId())
                .and(!kw.isEmpty(), w -> w.like(GwApiKeyDO::getName, kw).or().like(GwApiKeyDO::getKeyPrefix, kw)
                        .or().like(GwApiKeyDO::getOwner, kw))
                .eq(q.status() != null, GwApiKeyDO::getStatus, q.status())
                .orderByDesc(GwApiKeyDO::getCreatedAt)
                .orderByDesc(GwApiKeyDO::getId);
        Page<GwApiKeyDO> p = mapper.selectPage(new Page<>(q.page(), Math.min(q.size(), TeamRepositoryImpl.PAGE_SIZE_CLAMP)), qw);
        List<ApiKey> records = p.getRecords().stream().map(GwApiKeyTranslator::toEntity).toList();
        return new PageResult<>(records, p.getTotal());
    }

    @Override
    public Map<Long, Long> countByApp() {
        QueryWrapper<GwApiKeyDO> countW = new QueryWrapper<>();
        countW.select("app_id", "COUNT(*) AS cnt").groupBy("app_id");
        Map<Long, Long> out = new HashMap<>();
        for (Map<String, Object> row : mapper.selectMaps(countW)) {
            out.put(Long.valueOf(String.valueOf(row.get("app_id"))), Long.valueOf(String.valueOf(row.get("cnt"))));
        }
        return out;
    }

    @Override
    public void save(ApiKey apiKey) {
        GwApiKeyDO do_ = GwApiKeyTranslator.toDo(apiKey);
        mapper.insert(do_);
        apiKey.setId(do_.getId());
    }

    @Override
    public void update(ApiKey apiKey) {
        mapper.updateById(GwApiKeyTranslator.toDo(apiKey));
    }

    @Override
    public void deleteById(Long id) {
        mapper.deleteById(id);
    }

    @Override
    public void setRouteOverride(Long keyId, Long routeId) {
        mapper.update(null, new LambdaUpdateWrapper<GwApiKeyDO>()
                .eq(GwApiKeyDO::getId, keyId)
                .set(GwApiKeyDO::getRouteId, routeId));
    }

    @Override
    public void backfillOwner(Long keyId, String owner) {
        mapper.update(null, new LambdaUpdateWrapper<GwApiKeyDO>()
                .eq(GwApiKeyDO::getId, keyId)
                .isNull(GwApiKeyDO::getOwner) // 仅补录未设置归属的行（owner = NULL 恒 false，必须 IS NULL）
                .set(GwApiKeyDO::getOwner, owner));
    }

    @Override
    public void setStatus(Long keyId, Integer status) {
        GwApiKeyDO patch = new GwApiKeyDO();
        patch.setId(keyId);
        patch.setStatus(status);
        mapper.updateById(patch);
    }

    @Override
    public void disableAllOfMember(long memberId) {
        mapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<GwApiKeyDO>()
                .eq(GwApiKeyDO::getOwnerMemberId, memberId)
                .set(GwApiKeyDO::getStatus, 0));
    }

    @Override
    public int transferOwnership(long fromMemberId, long toMemberId) {
        return mapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<GwApiKeyDO>()
                .eq(GwApiKeyDO::getOwnerMemberId, fromMemberId)
                .set(GwApiKeyDO::getOwnerMemberId, toMemberId));
    }

    @Override
    public java.util.Map<Long, Long> countByOwnerGrouped() {
        return mapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<GwApiKeyDO>()
                        .isNotNull(GwApiKeyDO::getOwnerMemberId)).stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        GwApiKeyDO::getOwnerMemberId, java.util.stream.Collectors.counting()));
    }

    @Override
    public void updateOwnerMember(long keyId, long memberId) {
        GwApiKeyDO patch = new GwApiKeyDO();
        patch.setId(keyId);
        patch.setOwnerMemberId(memberId);
        mapper.updateById(patch);
    }

    @Override
    public PageResult<ApiKey> pageForPortal(PortalQuery q) {
        // 团队项目 id 集（跨表读收敛在 infra 内，GwAppMapper 直查）
        List<Long> projectIds = appMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<GwAppDO>()
                        .in(!q.teamIds().isEmpty(), GwAppDO::getTeamId, q.teamIds()))
                .stream().map(GwAppDO::getId).toList();
        LambdaQueryWrapper<GwApiKeyDO> qw = new LambdaQueryWrapper<GwApiKeyDO>()
                .and(w -> {
                    w.eq(GwApiKeyDO::getOwnerMemberId, q.memberId());
                    if (!projectIds.isEmpty()) {
                        w.or().in(GwApiKeyDO::getAppId, projectIds);
                    }
                })
                .like(q.keyword() != null && !q.keyword().isBlank(), GwApiKeyDO::getName, q.keyword())
                .orderByDesc(GwApiKeyDO::getId);
        Page<GwApiKeyDO> p = mapper.selectPage(new Page<>(q.page(), Math.min(q.size(), TeamRepositoryImpl.PAGE_SIZE_CLAMP)), qw);
        return new PageResult<>(p.getRecords().stream().map(GwApiKeyTranslator::toEntity).toList(), p.getTotal());
    }

    @Override
    public long countByOwner(long memberId) {
        return mapper.selectCount(new LambdaQueryWrapper<GwApiKeyDO>()
                .eq(GwApiKeyDO::getOwnerMemberId, memberId));
    }
}

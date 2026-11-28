package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.Provider;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.ProviderRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwChannelDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwProviderDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwChannelMapper;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwProviderMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwProviderTranslator;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProviderRepositoryImpl implements ProviderRepository {

    private final GwProviderMapper mapper;
    private final GwChannelMapper channelMapper;

    @Override
    public PageResult<Provider> page(PageQuery q) {
        String kw = q.keyword() == null ? "" : q.keyword().trim();
        LambdaQueryWrapper<GwProviderDO> qw = new LambdaQueryWrapper<GwProviderDO>()
                .and(!kw.isEmpty(), w -> w.like(GwProviderDO::getDisplayName, kw).or().like(GwProviderDO::getCode, kw)
                        .or().like(GwProviderDO::getAdapter, kw).or().like(GwProviderDO::getBaseUrl, kw))
                .orderByAsc(GwProviderDO::getId);
        Page<GwProviderDO> p = mapper.selectPage(new Page<>(q.page(), Math.min(q.size(), 500)), qw);
        return new PageResult<>(p.getRecords().stream().map(GwProviderTranslator::toEntity).toList(), p.getTotal());
    }

    @Override
    public Provider requireById(Long id) {
        Provider p = GwProviderTranslator.toEntity(mapper.selectById(id));
        if (p == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "厂商不存在");
        }
        return p;
    }

    @Override
    public boolean existsByCode(String code) {
        return mapper.selectCount(new LambdaQueryWrapper<GwProviderDO>().eq(GwProviderDO::getCode, code)) > 0;
    }

    @Override
    public void save(Provider provider) {
        GwProviderDO do_ = GwProviderTranslator.toDo(provider);
        mapper.insert(do_);
        provider.setId(do_.getId());
    }

    @Override
    public void update(Provider patch) {
        mapper.updateById(GwProviderTranslator.toDo(patch));
    }

    @Override
    public void deleteById(Long id) {
        mapper.deleteById(id);
    }

    @Override
    public long countChannelRefs(String providerCode) {
        return channelMapper.selectCount(new LambdaQueryWrapper<GwChannelDO>().eq(GwChannelDO::getProvider, providerCode));
    }
}

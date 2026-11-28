package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.Channel;
import com.zone.llmgateway.domain.repository.ChannelRepository;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwChannelDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwChannelMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwChannelTranslator;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ChannelRepositoryImpl implements ChannelRepository {

    private final GwChannelMapper mapper;

    @Override
    public PageResult<Channel> page(PageQuery q) {
        String kw = q.keyword() == null ? "" : q.keyword().trim();
        LambdaQueryWrapper<GwChannelDO> qw = new LambdaQueryWrapper<GwChannelDO>()
                .and(!kw.isEmpty(), w -> w.like(GwChannelDO::getCode, kw).or().like(GwChannelDO::getName, kw)
                        .or().like(GwChannelDO::getProvider, kw).or().like(GwChannelDO::getBaseUrl, kw))
                .orderByAsc(GwChannelDO::getId);
        Page<GwChannelDO> p = mapper.selectPage(new Page<>(q.page(), Math.min(q.size(), 500)), qw);
        List<Channel> records = p.getRecords().stream().map(GwChannelTranslator::toEntity).toList();
        return new PageResult<>(records, p.getTotal());
    }

    @Override
    public List<Channel> findAll() {
        return mapper.selectList(null).stream().map(GwChannelTranslator::toEntity).toList();
    }

    @Override
    public Channel requireById(Long id) {
        Channel c = GwChannelTranslator.toEntity(mapper.selectById(id));
        if (c == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "渠道不存在");
        }
        return c;
    }

    @Override
    public boolean existsByCode(String code) {
        return mapper.selectCount(new LambdaQueryWrapper<GwChannelDO>().eq(GwChannelDO::getCode, code)) > 0;
    }

    @Override
    public void save(Channel channel) {
        GwChannelDO do_ = GwChannelTranslator.toDo(channel);
        mapper.insert(do_);
        channel.setId(do_.getId());
    }

    @Override
    public void update(Channel patch) {
        mapper.updateById(GwChannelTranslator.toDo(patch));
    }

    @Override
    public void deleteById(Long id) {
        mapper.deleteById(id);
    }
}

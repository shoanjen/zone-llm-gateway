package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zone.llmgateway.domain.entity.IdentitySource;
import com.zone.llmgateway.domain.repository.IdentitySourceRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwIdentitySourceDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwIdentitySourceMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwIdentitySourceTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class IdentitySourceRepositoryImpl implements IdentitySourceRepository {

    private final GwIdentitySourceMapper mapper;

    @Override
    public IdentitySource findByType(String type) {
        return GwIdentitySourceTranslator.toEntity(mapper.selectOne(new LambdaQueryWrapper<GwIdentitySourceDO>()
                .eq(GwIdentitySourceDO::getType, type)));
    }

    @Override
    public List<IdentitySource> findAll() {
        return mapper.selectList(new LambdaQueryWrapper<GwIdentitySourceDO>()
                .orderByAsc(GwIdentitySourceDO::getId))
                .stream().map(GwIdentitySourceTranslator::toEntity).toList();
    }

    @Override
    public void save(IdentitySource source) {
        GwIdentitySourceDO existing = mapper.selectOne(new LambdaQueryWrapper<GwIdentitySourceDO>()
                .eq(GwIdentitySourceDO::getType, source.getType()));
        GwIdentitySourceDO row = GwIdentitySourceTranslator.toDo(source);
        if (existing == null) {
            mapper.insert(row);
            source.setId(row.getId());
        } else {
            row.setId(existing.getId());
            mapper.updateById(row);
            source.setId(existing.getId());
        }
    }

    @Override
    public void updateLastSyncAt(String type, java.time.LocalDateTime at) {
        GwIdentitySourceDO patch = new GwIdentitySourceDO();
        patch.setId(findByType(type) == null ? null : findByType(type).getId());
        patch.setLastSyncAt(at);
        if (patch.getId() != null) {
            mapper.updateById(patch);
        }
    }
}

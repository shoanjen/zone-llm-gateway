package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.domain.repository.ModelRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwModelDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwModelMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwModelTranslator;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ModelRepositoryImpl implements ModelRepository {

    private final GwModelMapper mapper;

    @Override
    public List<Model> findByChannel(Long channelId) {
        return mapper.selectList(new LambdaQueryWrapper<GwModelDO>().eq(GwModelDO::getChannelId, channelId)).stream()
                .map(GwModelTranslator::toEntity).toList();
    }

    @Override
    public List<Model> findAll() {
        return mapper.selectList(null).stream().map(GwModelTranslator::toEntity).toList();
    }

    @Override
    public Model requireById(Long id) {
        Model m = GwModelTranslator.toEntity(mapper.selectById(id));
        if (m == null) {
            throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "模型不存在");
        }
        return m;
    }

    @Override
    public void save(Model model) {
        GwModelDO do_ = GwModelTranslator.toDo(model);
        mapper.insert(do_);
        model.setId(do_.getId());
    }

    @Override
    public void update(Model patch) {
        mapper.updateById(GwModelTranslator.toDo(patch));
    }

    @Override
    public void deleteById(Long id) {
        mapper.deleteById(id);
    }

    @Override
    public void deleteByChannel(Long channelId) {
        mapper.delete(new LambdaQueryWrapper<GwModelDO>().eq(GwModelDO::getChannelId, channelId));
    }
}

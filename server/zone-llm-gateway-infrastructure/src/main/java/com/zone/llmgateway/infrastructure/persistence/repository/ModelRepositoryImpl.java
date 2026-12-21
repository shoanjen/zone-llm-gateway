package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.domain.repository.ModelRepository;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwModelDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwModelMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwModelTranslator;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
    public PageResult<Model> pageByChannel(ModelPageQuery q) {
        String kw = q.keyword() == null ? "" : q.keyword().trim();
        LambdaQueryWrapper<GwModelDO> qw = new LambdaQueryWrapper<GwModelDO>()
                .eq(GwModelDO::getChannelId, q.channelId())
                .like(!kw.isEmpty(), GwModelDO::getModelName, kw)
                .eq(q.capability() != null && !q.capability().isBlank(), GwModelDO::getCapability, q.capability())
                .orderByAsc(GwModelDO::getId);
        Page<GwModelDO> p = mapper.selectPage(new Page<>(q.page(), Math.min(q.size(), 200)), qw);
        List<Model> records = p.getRecords().stream().map(GwModelTranslator::toEntity).toList();
        return new PageResult<>(records, p.getTotal());
    }

    @Override
    public Map<Long, Long> countByChannel() {
        QueryWrapper<GwModelDO> countW = new QueryWrapper<>();
        countW.select("channel_id", "COUNT(*) AS cnt").groupBy("channel_id");
        Map<Long, Long> out = new HashMap<>();
        for (Map<String, Object> row : mapper.selectMaps(countW)) {
            out.put(Long.valueOf(String.valueOf(row.get("channel_id"))), Long.valueOf(String.valueOf(row.get("cnt"))));
        }
        return out;
    }

    @Override
    public long countByChannelId(Long channelId) {
        Long cnt = mapper.selectCount(new LambdaQueryWrapper<GwModelDO>().eq(GwModelDO::getChannelId, channelId));
        return cnt == null ? 0L : cnt;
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

    @Override
    public java.util.Optional<Model> findById(Long id) {
        return mapper.selectById(id) == null ? java.util.Optional.empty()
                : java.util.Optional.ofNullable(GwModelTranslator.toEntity(mapper.selectById(id)));
    }
}

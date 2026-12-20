package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.SyncRun;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.SyncRunRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwSyncRunDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwSyncRunMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwSyncRunTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SyncRunRepositoryImpl implements SyncRunRepository {

    private final GwSyncRunMapper mapper;

    @Override
    public void save(SyncRun run) {
        GwSyncRunDO row = GwSyncRunTranslator.toDo(run);
        mapper.insert(row);
        run.setId(row.getId());
    }

    @Override
    public PageResult<SyncRun> page(String sourceType, PageQuery q) {
        LambdaQueryWrapper<GwSyncRunDO> qw = new LambdaQueryWrapper<GwSyncRunDO>()
                .eq(sourceType != null && !sourceType.isBlank(), GwSyncRunDO::getSourceType, sourceType)
                .orderByDesc(GwSyncRunDO::getId);
        Page<GwSyncRunDO> p = mapper.selectPage(
                new Page<>(q.page(), Math.min(q.size(), TeamRepositoryImpl.PAGE_SIZE_CLAMP)), qw);
        return new PageResult<>(p.getRecords().stream().map(GwSyncRunTranslator::toEntity).toList(), p.getTotal());
    }
}

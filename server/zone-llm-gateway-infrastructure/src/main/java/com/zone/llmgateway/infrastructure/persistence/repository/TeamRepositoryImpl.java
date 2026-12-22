package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.TeamRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwTeamDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwTeamMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwTeamTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TeamRepositoryImpl implements TeamRepository {

    /** 身份域分页统一钳制（data-model.md 关键查询路径；防滥用自保护上限，非数据总量上限）。 */
    static final long PAGE_SIZE_CLAMP = 1000;

    private final GwTeamMapper mapper;

    @Override
    public PageResult<Team> page(PageQuery q) {
        String kw = q.keyword() == null ? "" : q.keyword().trim();
        LambdaQueryWrapper<GwTeamDO> qw = new LambdaQueryWrapper<GwTeamDO>()
                .and(!kw.isEmpty(), w -> w.like(GwTeamDO::getCode, kw).or().like(GwTeamDO::getName, kw))
                .orderByAsc(GwTeamDO::getId);
        Page<GwTeamDO> p = mapper.selectPage(new Page<>(q.page(), Math.min(q.size(), PAGE_SIZE_CLAMP)), qw);
        return new PageResult<>(p.getRecords().stream().map(GwTeamTranslator::toEntity).toList(), p.getTotal());
    }

    @Override
    public List<Team> findAll() {
        return mapper.selectList(new LambdaQueryWrapper<GwTeamDO>()
                .eq(GwTeamDO::getStatus, 1).orderByAsc(GwTeamDO::getId))
                .stream().map(GwTeamTranslator::toEntity).toList();
    }

    @Override
    public Team findByCode(String code) {
        return GwTeamTranslator.toEntity(mapper.selectOne(new LambdaQueryWrapper<GwTeamDO>()
                .eq(GwTeamDO::getCode, code)));
    }

    @Override
    public Team findById(long id) {
        return GwTeamTranslator.toEntity(mapper.selectById(id));
    }

    @Override
    public void save(Team team) {
        GwTeamDO row = GwTeamTranslator.toDo(team);
        mapper.insert(row);
        team.setId(row.getId());
    }

    @Override
    public void update(Team team) {
        mapper.updateById(GwTeamTranslator.toDo(team));
    }

    @Override
    public List<Team> findByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return mapper.selectBatchIds(ids).stream().map(GwTeamTranslator::toEntity).toList();
    }

    @Override
    public void delete(long id) {
        mapper.deleteById(id);
    }

    @Override
    public void setBudget(long id, java.math.BigDecimal limit, Integer alertPct, Integer hardStop) {
        mapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<GwTeamDO>()
                .eq(GwTeamDO::getId, id)
                .set(GwTeamDO::getBudgetLimit, limit)
                .set(GwTeamDO::getBudgetAlertPct, alertPct)
                .set(GwTeamDO::getBudgetHardStop, hardStop));
    }

    @Override
    public Team allBySourceAndExternalId(String source, String externalId) {
        return GwTeamTranslator.toEntity(mapper.selectOne(new LambdaQueryWrapper<GwTeamDO>()
                .eq(GwTeamDO::getSource, source)
                .eq(GwTeamDO::getExternalId, externalId)));
    }

    @Override
    public List<Team> listBySource(String source) {
        return mapper.selectList(new LambdaQueryWrapper<GwTeamDO>()
                .eq(GwTeamDO::getSource, source).orderByAsc(GwTeamDO::getId))
                .stream().map(GwTeamTranslator::toEntity).toList();
    }
}

package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.AuditRecord;
import com.zone.llmgateway.domain.repository.AdminAuditRepository;
import com.zone.llmgateway.domain.repository.AuditPageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAdminAuditDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAdminAuditMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwAdminAuditTranslator;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 审计台账仓储实现（批 4）：只增写入 + 筛选分页（时间倒序+id 次键）+ 保留期批删。
 */
@Repository
@RequiredArgsConstructor
public class AdminAuditRepositoryImpl implements AdminAuditRepository {

    private final GwAdminAuditMapper mapper;

    @Override
    public void batchInsert(List<AuditRecord> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        for (AuditRecord r : records) {
            mapper.insert(GwAdminAuditTranslator.toDO(r));
        }
    }

    @Override
    public AuditRecord findById(Long id) {
        return id == null ? null : GwAdminAuditTranslator.toEntity(mapper.selectById(id));
    }

    @Override
    public PageResult<AuditRecord> pageByFilter(AuditPageQuery query) {
        LambdaQueryWrapper<GwAdminAuditDO> qw = new LambdaQueryWrapper<GwAdminAuditDO>()
                .ge(query.from() != null, GwAdminAuditDO::getCreatedAt, query.from())
                .le(query.to() != null, GwAdminAuditDO::getCreatedAt, query.to())
                .eq(query.actor() != null && !query.actor().isBlank(), GwAdminAuditDO::getActorName, query.actor())
                .eq(query.action() != null && !query.action().isBlank(), GwAdminAuditDO::getAction, query.action())
                .eq(query.resourceType() != null && !query.resourceType().isBlank(), GwAdminAuditDO::getResourceType, query.resourceType())
                .eq(query.resourceId() != null && !query.resourceId().isBlank(), GwAdminAuditDO::getResourceId, query.resourceId())
                .eq(query.result() != null && !query.result().isBlank(), GwAdminAuditDO::getResult, query.result())
                .and(query.keyword() != null && !query.keyword().isBlank(), w -> w
                        .like(GwAdminAuditDO::getSummary, query.keyword())
                        .or().like(GwAdminAuditDO::getResourceId, query.keyword())
                        .or().like(GwAdminAuditDO::getActorName, query.keyword())
                        .or().like(GwAdminAuditDO::getCode, query.keyword()))
                .orderByDesc(GwAdminAuditDO::getCreatedAt)
                .orderByDesc(GwAdminAuditDO::getId);
        Page<GwAdminAuditDO> p = mapper.selectPage(new Page<>(Math.max(query.page(), 1),
                Math.min(Math.max(query.size(), 1), 100)), qw);
        List<AuditRecord> rows = p.getRecords().stream().map(GwAdminAuditTranslator::toEntity).toList();
        return new PageResult<>(rows, p.getTotal());
    }

    @Override
    public long countByIdRange(LocalDateTime from, LocalDateTime to) {
        LambdaQueryWrapper<GwAdminAuditDO> qw = new LambdaQueryWrapper<GwAdminAuditDO>()
                .ge(from != null, GwAdminAuditDO::getCreatedAt, from)
                .le(to != null, GwAdminAuditDO::getCreatedAt, to);
        return mapper.selectCount(qw);
    }

    @Override
    public long deleteOlderBatch(LocalDateTime before, int limit) {
        List<Long> ids = mapper.selectList(new LambdaQueryWrapper<GwAdminAuditDO>()
                .select(GwAdminAuditDO::getId)
                .lt(GwAdminAuditDO::getCreatedAt, before)
                .last("LIMIT " + Math.max(limit, 1)))
                .stream().map(GwAdminAuditDO::getId).toList();
        if (ids.isEmpty()) {
            return 0;
        }
        long n = mapper.deleteByIds(ids);
        ZoneLog.info("AdminAuditRepositoryImpl", "deleteOlderBatch", "审计保留期批删：本批 {} 条（截止 {}）", n, before);
        return n;
    }
}

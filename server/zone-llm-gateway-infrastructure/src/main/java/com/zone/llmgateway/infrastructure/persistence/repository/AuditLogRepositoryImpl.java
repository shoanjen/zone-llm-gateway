package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.AuditLog;
import com.zone.llmgateway.domain.repository.AuditLogRepository;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAuditLogDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAuditLogMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwAuditLogTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AuditLogRepositoryImpl implements AuditLogRepository {

    private final GwAuditLogMapper mapper;

    @Override
    public PageResult<AuditLog> page(long page, long size) {
        Page<GwAuditLogDO> p = mapper.selectPage(new Page<>(page, Math.min(size, 200)),
                new LambdaQueryWrapper<GwAuditLogDO>().orderByDesc(GwAuditLogDO::getCreatedAt));
        List<AuditLog> records = p.getRecords().stream().map(GwAuditLogTranslator::toEntity).toList();
        return new PageResult<>(records, p.getTotal());
    }

    @Override
    public void record(AuditLog entry) {
        GwAuditLogDO l = new GwAuditLogDO();
        l.setAdminUserId(entry.getAdminUserId());
        l.setUsername(entry.getUsername());
        l.setAction(entry.getAction());
        l.setResourceType(entry.getResourceType());
        l.setResourceId(entry.getResourceId());
        l.setBeforeJson(entry.getBeforeJson());
        l.setAfterJson(entry.getAfterJson());
        l.setIp(entry.getIp());
        l.setCreatedAt(LocalDateTime.now());
        mapper.insert(l);
    }
}

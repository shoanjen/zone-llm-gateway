package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.RequestLog;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.RequestLogRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwRequestLogDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwRequestLogMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwRequestLogTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RequestLogRepositoryImpl implements RequestLogRepository {

    private final GwRequestLogMapper mapper;

    @Override
    public PageResult<RequestLog> page(LogQuery q) {
        LambdaQueryWrapper<GwRequestLogDO> qw = new LambdaQueryWrapper<GwRequestLogDO>()
                .eq(q.appId() != null, GwRequestLogDO::getAppId, q.appId())
                .eq(q.alias() != null && !q.alias().isBlank(), GwRequestLogDO::getAlias, q.alias())
                .eq(q.channelId() != null, GwRequestLogDO::getChannelId, q.channelId())
                .eq(q.traceId() != null && !q.traceId().isBlank(), GwRequestLogDO::getTraceId, q.traceId())
                .ge(q.start() != null, GwRequestLogDO::getCreatedAt, q.start())
                .le(q.end() != null, GwRequestLogDO::getCreatedAt, q.end())
                .orderByDesc(GwRequestLogDO::getCreatedAt);
        if ("success".equals(q.status())) {
            qw.lt(GwRequestLogDO::getHttpStatus, 400);
        } else if ("failed".equals(q.status())) {
            qw.ge(GwRequestLogDO::getHttpStatus, 400);
        }
        Page<GwRequestLogDO> p = mapper.selectPage(new Page<>(q.page(), Math.min(q.size(), 200)), qw);
        List<RequestLog> records = p.getRecords().stream().map(GwRequestLogTranslator::toEntity).toList();
        return new PageResult<>(records, p.getTotal());
    }

    @Override
    public RequestLog findByTraceId(String traceId) {
        return GwRequestLogTranslator.toEntity(mapper.selectOne(new LambdaQueryWrapper<GwRequestLogDO>()
                .eq(GwRequestLogDO::getTraceId, traceId)));
    }

    @Override
    public List<RequestLog> listByCreatedAtRange(LocalDateTime start, LocalDateTime end) {
        return mapper.selectList(new LambdaQueryWrapper<GwRequestLogDO>()
                        .ge(GwRequestLogDO::getCreatedAt, start)
                        .lt(GwRequestLogDO::getCreatedAt, end)).stream()
                .map(GwRequestLogTranslator::toEntity)
                .toList();
    }
}

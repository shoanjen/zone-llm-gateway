package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.domain.repository.UsageStatRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwUsageStatDayMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwUsageStatDayTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class UsageStatRepositoryImpl implements UsageStatRepository {

    private final GwUsageStatDayMapper mapper;

    @Override
    public List<UsageStatDay> listByDateRange(LocalDate start, LocalDate end) {
        return mapper.selectList(new LambdaQueryWrapper<GwUsageStatDayDO>()
                        .ge(GwUsageStatDayDO::getStatDate, start)
                        .le(GwUsageStatDayDO::getStatDate, end)).stream()
                .map(GwUsageStatDayTranslator::toEntity)
                .toList();
    }
}

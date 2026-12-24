package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.ApprovalRequest;
import com.zone.llmgateway.domain.repository.ApprovalQuery;
import com.zone.llmgateway.domain.repository.ApprovalRequestRepository;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.valueobject.ApprovalStatus;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApprovalRequestDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwApprovalRequestMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwApprovalRequestTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 申请单仓储实现（批 3b）：CAS 转移走 mapper 原生 SQL；范围筛选走 Lambda wrapper（size 钳 100）。
 */
@Service
@RequiredArgsConstructor
public class ApprovalRequestRepositoryImpl implements ApprovalRequestRepository {

    private static final long PAGE_SIZE_CLAMP = 100;

    private final GwApprovalRequestMapper mapper;

    @Override
    public ApprovalRequest save(ApprovalRequest request) {
        GwApprovalRequestDO d = GwApprovalRequestTranslator.toDo(request);
        d.setPendingFlag(request.isPending() ? 1 : null);
        d.setCreatedAt(LocalDateTime.now());
        mapper.insert(d);
        request.setId(d.getId());
        request.setPendingFlag(d.getPendingFlag());
        request.setCreatedAt(d.getCreatedAt());
        return request;
    }

    @Override
    public ApprovalRequest findById(long id) {
        return GwApprovalRequestTranslator.toEntity(mapper.selectById(id));
    }

    @Override
    public boolean existsPending(long appId, String type, long applicantMemberId, String field) {
        LambdaQueryWrapper<GwApprovalRequestDO> qw = new LambdaQueryWrapper<GwApprovalRequestDO>()
                .eq(GwApprovalRequestDO::getAppId, appId)
                .eq(GwApprovalRequestDO::getType, type)
                .eq(GwApprovalRequestDO::getApplicantMemberId, applicantMemberId)
                .eq(GwApprovalRequestDO::getStatus, ApprovalStatus.PENDING.name());
        if (field == null) {
            qw.isNull(GwApprovalRequestDO::getField);
        } else {
            qw.eq(GwApprovalRequestDO::getField, field);
        }
        return mapper.selectCount(qw) > 0;
    }

    @Override
    public boolean decide(long id, ApprovalStatus to, long approverMemberId, String rejectReason, LocalDateTime claimExpireAt) {
        return mapper.casDecide(id, to.name(), approverMemberId, LocalDateTime.now(), rejectReason, claimExpireAt) == 1;
    }

    @Override
    public boolean cancel(long id) {
        return mapper.casCancel(id, LocalDateTime.now()) == 1;
    }

    @Override
    public boolean claim(long id) {
        return mapper.casClaim(id) == 1;
    }

    @Override
    public PageResult<ApprovalRequest> pageByScope(ApprovalQuery query) {
        LambdaQueryWrapper<GwApprovalRequestDO> qw = new LambdaQueryWrapper<GwApprovalRequestDO>()
                .in(query.teamIds() != null, GwApprovalRequestDO::getTeamId, query.teamIds() == null ? List.of() : query.teamIds())
                .eq(query.type() != null, GwApprovalRequestDO::getType, query.type())
                .eq(query.status() != null, GwApprovalRequestDO::getStatus,
                        query.status() == null ? null : query.status().name())
                .orderByDesc(GwApprovalRequestDO::getId);
        Page<GwApprovalRequestDO> p = mapper.selectPage(new Page<>(Math.max(query.page(), 1),
                Math.min(Math.max(query.size(), 1), PAGE_SIZE_CLAMP)), qw);
        return new PageResult<>(p.getRecords().stream().map(GwApprovalRequestTranslator::toEntity).toList(), p.getTotal());
    }

    @Override
    public PageResult<ApprovalRequest> pageByApplicant(long applicantMemberId, long page, long size) {
        LambdaQueryWrapper<GwApprovalRequestDO> qw = new LambdaQueryWrapper<GwApprovalRequestDO>()
                .eq(GwApprovalRequestDO::getApplicantMemberId, applicantMemberId)
                .orderByDesc(GwApprovalRequestDO::getId);
        Page<GwApprovalRequestDO> p = mapper.selectPage(new Page<>(Math.max(page, 1),
                Math.min(Math.max(size, 1), PAGE_SIZE_CLAMP)), qw);
        return new PageResult<>(p.getRecords().stream().map(GwApprovalRequestTranslator::toEntity).toList(), p.getTotal());
    }

    @Override
    public int expireOverdueClaims() {
        return mapper.expireOverdueClaims(LocalDateTime.now());
    }
}

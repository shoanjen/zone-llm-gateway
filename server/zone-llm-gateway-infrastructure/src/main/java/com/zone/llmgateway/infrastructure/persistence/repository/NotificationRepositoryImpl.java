package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zone.llmgateway.domain.entity.Notification;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import java.util.Optional;
import com.zone.llmgateway.domain.repository.NotificationRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwNotificationDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwNotificationMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwNotificationTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 站内通知仓储实现（FR-23 / spec usage-governance R9）。
 */
@Service
@RequiredArgsConstructor
public class NotificationRepositoryImpl implements NotificationRepository {

    private final GwNotificationMapper mapper;

    @Override
    public void record(Notification n) {
        GwNotificationDO d = new GwNotificationDO();
        d.setType(n.getType());
        d.setLevel(n.getLevel());
        d.setTitle(n.getTitle());
        d.setContent(n.getContent());
        d.setResourceType(n.getResourceType());
        d.setResourceId(n.getResourceId());
        d.setReadStatus(0);
        d.setCreatedAt(LocalDateTime.now());
        mapper.insert(d);
    }

    @Override
    public List<Notification> list(boolean onlyUnread, int limit) {
        LambdaQueryWrapper<GwNotificationDO> qw = new LambdaQueryWrapper<GwNotificationDO>()
                .orderByDesc(GwNotificationDO::getCreatedAt)
                .last("limit " + Math.min(Math.max(limit, 1), 200));
        if (onlyUnread) {
            qw.eq(GwNotificationDO::getReadStatus, 0);
        }
        return mapper.selectList(qw).stream()
                .map(GwNotificationTranslator::toEntity)
                .toList();
    }

    @Override
    public long unreadCount() {
        return mapper.selectCount(new LambdaQueryWrapper<GwNotificationDO>()
                .eq(GwNotificationDO::getReadStatus, 0));
    }

    @Override
    public void markRead(Long id) {
        GwNotificationDO patch = new GwNotificationDO();
        patch.setId(id);
        patch.setReadStatus(1);
        patch.setReadAt(LocalDateTime.now());
        mapper.updateById(patch);
    }

    @Override
    public Optional<Notification> findById(Long id) {
        return java.util.Optional.ofNullable(GwNotificationTranslator.toEntity(mapper.selectById(id)));
    }

    @Override
    public int markAllRead() {
        GwNotificationDO patch = new GwNotificationDO();
        patch.setReadStatus(1);
        patch.setReadAt(LocalDateTime.now());
        return mapper.update(patch, new LambdaQueryWrapper<GwNotificationDO>()
                .eq(GwNotificationDO::getReadStatus, 0));
    }
}

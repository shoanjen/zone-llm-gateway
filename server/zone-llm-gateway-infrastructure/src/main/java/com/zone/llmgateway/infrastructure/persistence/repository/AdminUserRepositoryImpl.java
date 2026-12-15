package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zone.llmgateway.domain.entity.AdminUser;
import com.zone.llmgateway.domain.repository.AdminUserRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAdminUserDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAdminUserMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwAdminUserTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AdminUserRepositoryImpl implements AdminUserRepository {

    private final GwAdminUserMapper mapper;

    @Override
    public AdminUser findByUsername(String username) {
        return GwAdminUserTranslator.toEntity(mapper.selectOne(new LambdaQueryWrapper<GwAdminUserDO>()
                .eq(GwAdminUserDO::getUsername, username)));
    }

    @Override
    public long count() {
        return mapper.selectCount(null);
    }

    @Override
    public void save(AdminUser admin) {
        GwAdminUserDO row = GwAdminUserTranslator.toDo(admin);
        mapper.insert(row);
        admin.setId(row.getId());
    }

    @Override
    public void recordLogin(Long id, LocalDateTime at) {
        GwAdminUserDO patch = new GwAdminUserDO();
        patch.setId(id);
        patch.setLastLoginAt(at);
        mapper.updateById(patch);
    }
}

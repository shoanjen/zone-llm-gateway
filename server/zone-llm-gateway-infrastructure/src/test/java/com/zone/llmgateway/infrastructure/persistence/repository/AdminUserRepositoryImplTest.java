package com.zone.llmgateway.infrastructure.persistence.repository;

import com.zone.llmgateway.domain.entity.AdminUser;
import com.zone.llmgateway.domain.repository.AdminUserRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAdminUserDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAdminUserMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 管理员仓储计数/保存用例（首管理员初始化的支撑面）：计数委托 selectCount、保存转换 DO 落库并回写自增 id。
 */
class AdminUserRepositoryImplTest {

    private final GwAdminUserMapper mapper = Mockito.mock(GwAdminUserMapper.class);
    private final AdminUserRepository repo = new AdminUserRepositoryImpl(mapper);

    @Test
    void count_shouldDelegateToSelectCount() {
        Mockito.when(mapper.selectCount(Mockito.any())).thenReturn(2L);
        assertEquals(2L, repo.count());
    }

    @Test
    void save_shouldInsertRowAndBackfillId() {
        Mockito.when(mapper.insert(Mockito.any(GwAdminUserDO.class))).thenAnswer(inv -> {
            inv.getArgument(0, GwAdminUserDO.class).setId(9L);
            return 1;
        });
        AdminUser admin = new AdminUser();
        admin.setUsername("admin");
        admin.setPasswordHash("bcrypt-hash");
        admin.setStatus(1);
        repo.save(admin);
        ArgumentCaptor<GwAdminUserDO> cap = ArgumentCaptor.forClass(GwAdminUserDO.class);
        Mockito.verify(mapper).insert(cap.capture());
        assertEquals("admin", cap.getValue().getUsername());
        assertEquals("bcrypt-hash", cap.getValue().getPasswordHash());
        assertEquals(Integer.valueOf(1), cap.getValue().getStatus());
        assertEquals(9L, admin.getId(), "自增 id 应回写实体");
    }
}

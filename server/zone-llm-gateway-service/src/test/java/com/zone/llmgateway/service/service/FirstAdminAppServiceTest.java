package com.zone.llmgateway.service.service;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.entity.AdminUser;
import com.zone.llmgateway.domain.repository.AdminUserRepository;
import com.zone.llmgateway.service.request.AdminInitCmd;
import com.zone.llmgateway.service.service.impl.FirstAdminAppServiceImpl;
import com.zone.middleware.common.exception.ZoneBusinessException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 首管理员初始化用例测试：空表+密码创建（BCrypt）/表非空跳过不覆盖/未配密码跳过/入参定界/并发首启幂等。
 */
class FirstAdminAppServiceTest {

    private final AdminUserRepository adminUserRepository = mock(AdminUserRepository.class);
    private final FirstAdminAppService service = new FirstAdminAppServiceImpl(adminUserRepository);

    @Test
    void emptyTableWithPassword_shouldCreateWithBcryptHash() {
        when(adminUserRepository.count()).thenReturn(0L);
        ArgumentCaptor<AdminUser> cap = ArgumentCaptor.forClass(AdminUser.class);
        assertTrue(service.ensureFirstAdmin(new AdminInitCmd("admin", "test-pass-123")));
        verify(adminUserRepository).save(cap.capture());
        assertEquals("admin", cap.getValue().getUsername());
        assertNotEquals("test-pass-123", cap.getValue().getPasswordHash());
        assertTrue(new BCryptPasswordEncoder().matches("test-pass-123", cap.getValue().getPasswordHash()));
    }

    @Test
    void existingAdmin_shouldSkipAndNeverOverwrite() {
        when(adminUserRepository.count()).thenReturn(1L);
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", "test-pass-123")));
        verify(adminUserRepository, never()).save(any());
    }

    @Test
    void emptyTableWithoutPassword_shouldSkipWithHint() {
        when(adminUserRepository.count()).thenReturn(0L);
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", "")));
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", null)));
        verify(adminUserRepository, never()).save(any());
    }

    @Test
    void invalidInputs_shouldThrowParamInvalid() {
        when(adminUserRepository.count()).thenReturn(0L);
        assertThrows(ZoneBusinessException.class,
                () -> service.ensureFirstAdmin(new AdminInitCmd("a".repeat(33), "test-pass-123")));
        assertThrows(ZoneBusinessException.class,
                () -> service.ensureFirstAdmin(new AdminInitCmd("admin", "short7")));
        assertThrows(ZoneBusinessException.class,
                () -> service.ensureFirstAdmin(new AdminInitCmd("admin", "x".repeat(73))));
    }

    @Test
    void duplicateKeyOnConcurrentFirstBoot_shouldTreatAsCreated() {
        when(adminUserRepository.count()).thenReturn(0L);
        doThrow(new DuplicateKeyException("uk_admin_username")).when(adminUserRepository).save(any());
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", "test-pass-123")));
    }
}

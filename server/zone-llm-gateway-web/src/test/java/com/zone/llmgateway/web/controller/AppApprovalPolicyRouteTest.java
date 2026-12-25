package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.service.response.AppApprovalPolicyRes;
import com.zone.llmgateway.service.service.AppAdminService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 批 3b T022 装配回归：/apps/approval-policy 的 Boolean 载荷经 @Valid 真校验
 * （实弹教训：@Min/@Max 挂 Boolean 触发 HV000030 落 SYS——本测试对该类约束失配敏感）。
 */
class AppApprovalPolicyRouteTest {

    private final AppAdminService service = mock(AppAdminService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new AppController(service)).build();
    }

    @Test
    void approvalPolicy_booleanPayload_passesValidation() throws Exception {
        when(service.setApprovalPolicy(any())).thenReturn(new AppApprovalPolicyRes(2L, true, false));
        mvc.perform(post("/api/admin/v1/apps/approval-policy").contentType("application/json")
                        .content("{\"appId\":2,\"keyIssue\":true,\"quotaIncrease\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.keyIssue").value(true))
                .andExpect(jsonPath("$.data.quotaIncrease").value(false));
    }

    @Test
    void approvalPolicy_missingAppId_isParamInvalid() throws Exception {
        // standalone 无全局 advice：@Valid 失败即标准 400（生产由 ZoneGlobalExceptionAdvice 渲染 HTTP 200 + BIZ-4001）
        mvc.perform(post("/api/admin/v1/apps/approval-policy").contentType("application/json")
                        .content("{\"keyIssue\":true}"))
                .andExpect(status().isBadRequest());
    }
}

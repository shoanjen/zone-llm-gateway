package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.request.KeyIssueReq;
import com.zone.llmgateway.service.request.PortalScope;
import com.zone.llmgateway.service.response.ApiKeyRes;
import com.zone.llmgateway.service.response.DeletedRes;
import com.zone.llmgateway.service.response.KeyIssuedRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.PortalModelRes;
import com.zone.llmgateway.service.response.PortalOverviewRes;
import com.zone.llmgateway.service.response.PortalProjectRes;
import com.zone.llmgateway.service.service.MemberAdminService;
import com.zone.llmgateway.service.service.PortalAppService;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import com.zone.middleware.security.context.ZoneSecurityContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 成员自助门户接入（US5，spec 003 contracts §6）：范围=本人密钥 + 本人所属团队项目；
 * 全员可见（矩阵：P/TA/M），数据面签名不涉及。
 */
@Tag(name = "自助门户", description = "成员自助：概览/密钥/模型目录/接入示例（spec 003 contracts §6）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck
@RequiredArgsConstructor
public class PortalController {

    private final PortalAppService portalAppService;
    private final MemberAdminService memberAdminService;

    /**
     * 门户概览：密钥数 + 团队项目配额。
     */
    @Operation(summary = "门户概览")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.MEMBER})
    @PostMapping("/portal/overview")
    public ZoneResult<PortalOverviewRes> overview() {
        return ZoneResult.ok(portalAppService.overview(scope()));
    }

    /**
     * 门户可见密钥分页。
     */
    @Operation(summary = "门户密钥分页")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.MEMBER})
    @PostMapping("/portal/keys/page")
    public ZoneResult<PageRes<ApiKeyRes>> keysPage(@Valid @RequestBody com.zone.llmgateway.service.request.PortalKeysPageReq req) {
        return ZoneResult.ok(portalAppService.keysPage(scope(), (int) req.getPage(), (int) req.getSize(), req.getKeyword()));
    }

    /**
     * 自助签发密钥（projectId 须属本人团队）。
     */
    @Operation(summary = "门户签发密钥（明文一次性）")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.MEMBER})
    @PostMapping("/portal/keys/issue")
    public ZoneResult<KeyIssuedRes> issue(@Valid @RequestBody KeyIssueReq req) {
        return ZoneResult.ok(portalAppService.issueKey(scope(), req));
    }

    /**
     * 启停门户密钥。
     */
    @Operation(summary = "门户密钥启停")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.MEMBER})
    @PostMapping("/portal/keys/status")
    public ZoneResult<ApiKeyRes> keyStatus(@Valid @RequestBody com.zone.llmgateway.service.request.KeyStatusReq req) {
        return ZoneResult.ok(portalAppService.keyStatus(scope(), req.getKeyId(), req.getStatus()));
    }

    /**
     * 删除门户密钥。
     */
    @Operation(summary = "门户密钥删除")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.MEMBER})
    @PostMapping("/portal/keys/delete")
    public ZoneResult<DeletedRes> keyDelete(@Valid @RequestBody com.zone.llmgateway.service.request.IdReq req) {
        return ZoneResult.ok(portalAppService.keyDelete(scope(), req.getId()));
    }

    /**
     * 可用模型目录（与 /v1/models 同源）。
     */
    @Operation(summary = "可用模型目录")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.MEMBER})
    @PostMapping("/portal/models")
    public ZoneResult<List<PortalModelRes>> models() {
        return ZoneResult.ok(portalAppService.models());
    }

    /**
     * 本人所属团队下的启用项目（建钥选择器）。
     */
    @Operation(summary = "本团队项目清单")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN, RequireRole.MEMBER})
    @GetMapping("/portal/projects")
    public ZoneResult<List<PortalProjectRes>> projects() {
        return ZoneResult.ok(portalAppService.projects(scope()));
    }

    /** 会话 → PortalScope（uid + 所属团队集合全量）。 */
    private PortalScope scope() {
        AdminSession session = ZoneSecurityContext.currentUser(AdminSession.class);
        if (session == null || session.userId() == null) {
            throw new ZoneBusinessException(BusinessError.UNAUTHORIZED, "未登录或会话已过期");
        }
        long memberId;
        try {
            memberId = Long.parseLong(session.userId());
        } catch (NumberFormatException e) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "会话载荷非法");
        }
        List<Long> teamIds = memberAdminService.memberTeamIds(memberId);
        return new PortalScope(memberId, teamIds);
    }


}

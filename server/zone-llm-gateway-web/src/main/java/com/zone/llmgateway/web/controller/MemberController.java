package com.zone.llmgateway.web.controller;

import com.zone.llmgateway.web.audit.Audited;
import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.request.BindIdentityReq;
import com.zone.llmgateway.service.request.ChangePasswordReq;
import com.zone.llmgateway.service.request.IdReq;
import com.zone.llmgateway.service.request.MemberPageReq;
import com.zone.llmgateway.service.request.MemberStatusReq;
import com.zone.llmgateway.service.request.MemberTeamsReq;
import com.zone.llmgateway.service.request.MemberUpsertReq;
import com.zone.llmgateway.service.request.ResetPasswordReq;
import com.zone.llmgateway.service.request.TransferKeysReq;
import com.zone.llmgateway.service.request.UnbindIdentityReq;
import com.zone.llmgateway.service.response.ChangePasswordRes;
import com.zone.llmgateway.service.response.MemberDetailRes;
import com.zone.llmgateway.service.response.MemberRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.ResetPasswordRes;
import com.zone.llmgateway.service.response.TransferKeysRes;
import com.zone.llmgateway.service.service.MemberAdminService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.common.result.ZoneResult;
import com.zone.llmgateway.web.auth.RequireRole;
import com.zone.middleware.security.annotation.ZoneSignCheck;
import com.zone.middleware.security.context.ZoneSecurityContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 成员名册接入（US2）：动作式 POST + 签名鉴权链（requireLogin；RBAC 注解由 US3 统一矩阵补齐）。
 * changePassword 为本人语义（成员 id 自会话解析，非客户端传参）。
 */
@Tag(name = "成员名册", description = "成员 CRUD/启停/团队归属/移交/重置密码/登录身份绑定解绑（spec 003 contracts §3）")
@RestController
@RequestMapping("${llm-gateway.admin.path-prefix:/api/admin/v1}")
@ZoneSignCheck
@RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN})
@RequiredArgsConstructor
public class MemberController {

    private final MemberAdminService memberAdminService;

    /**
     * 成员分页：关键字命中账号/姓名/手机号/邮箱。
     */
    @Operation(summary = "成员分页（关键字检索）")
    @ZoneSignCheck(requireLogin = true)
    @PostMapping("/members/page")
    public ZoneResult<PageRes<MemberRes>> page(@Valid @RequestBody MemberPageReq req) {
        return ZoneResult.ok(memberAdminService.page(req));
    }

    /**
     * 成员详情：含登录身份清单。
     */
    @Operation(summary = "成员详情（含登录身份）")
    @ZoneSignCheck(requireLogin = true)
    @PostMapping("/members/detail")
    public ZoneResult<MemberDetailRes> detail(@Valid @RequestBody IdReq req) {
        return ZoneResult.ok(memberAdminService.detail(req));
    }

    /**
     * 创建成员：本地账号，BCrypt 落库。
     */
    @Operation(summary = "创建成员（本地账号）")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/members/create")
    @Audited(action = "create_member", resourceType = "member")
    public ZoneResult<MemberRes> create(@Valid @RequestBody MemberUpsertReq req) {
        return ZoneResult.ok(memberAdminService.create(req));
    }

    /**
     * 更新成员：部分更新语义，账号不可改。
     */
    @Operation(summary = "更新成员（部分更新）")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/members/update")
    @Audited(action = "update_member", resourceType = "member")
    public ZoneResult<MemberRes> update(@Valid @RequestBody MemberUpsertReq req) {
        return ZoneResult.ok(memberAdminService.update(req));
    }

    /**
     * 启停成员：停用级联停密钥+吊销会话；启用不恢复密钥。
     */
    @Operation(summary = "启停成员（停用级联）")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/members/status")
    @Audited(action = "update_member_status", resourceType = "member")
    public ZoneResult<MemberRes> status(@Valid @RequestBody MemberStatusReq req) {
        return ZoneResult.ok(memberAdminService.status(req));
    }

    /**
     * 全量重设团队归属：一人多团队。
     */
    @Operation(summary = "重设成员团队归属")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN, RequireRole.TEAM_ADMIN})
    @PostMapping("/members/teams")
    @Audited(action = "update_member_teams", resourceType = "member")
    public ZoneResult<MemberRes> teams(@Valid @RequestBody MemberTeamsReq req) {
        return ZoneResult.ok(memberAdminService.teams(req));
    }

    /**
     * 密钥移交：历史用量保留原归属。
     */
    @Operation(summary = "密钥移交")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/members/transfer-keys")
    @Audited(action = "transfer_keys", resourceType = "api_key")
    public ZoneResult<TransferKeysRes> transferKeys(@Valid @RequestBody TransferKeysReq req) {
        return ZoneResult.ok(memberAdminService.transferKeys(req));
    }

    /**
     * 重置密码：缺省生成随机口令（一次性展示），重置后强制下线。
     */
    @Operation(summary = "重置密码（可生成随机口令）")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/members/reset-password")
    @Audited(action = "reset_member_password", resourceType = "member")
    public ZoneResult<ResetPasswordRes> resetPassword(@Valid @RequestBody ResetPasswordReq req) {
        return ZoneResult.ok(memberAdminService.resetPassword(req));
    }

    /**
     * 本人改密：成员 id 自会话解析（uid），客户端不可代传。
     */
    @Operation(summary = "本人改密")
    @ZoneSignCheck(requireLogin = true)
    @PostMapping("/members/change-password")
    @Audited(action = "change_password", resourceType = "member")
    public ZoneResult<ChangePasswordRes> changePassword(@Valid @RequestBody ChangePasswordReq req) {
        return ZoneResult.ok(memberAdminService.changePassword(selfMemberId(), req));
    }

    /**
     * 绑定外部登录身份。
     */
    @Operation(summary = "绑定登录身份")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/members/identities/bind")
    @Audited(action = "bind_identity", resourceType = "member")
    public ZoneResult<MemberRes> bindIdentity(@Valid @RequestBody BindIdentityReq req) {
        return ZoneResult.ok(memberAdminService.bindIdentity(req.getMemberId(), req.getSource(),
                req.getExternalId(), req.getDisplayName()));
    }

    /**
     * 解绑外部登录身份。
     */
    @Operation(summary = "解绑登录身份")
    @ZoneSignCheck(requireLogin = true)
    @RequireRole({RequireRole.PLATFORM_ADMIN})
    @PostMapping("/members/identities/unbind")
    @Audited(action = "unbind_identity", resourceType = "member")
    public ZoneResult<MemberRes> unbindIdentity(@Valid @RequestBody UnbindIdentityReq req) {
        return ZoneResult.ok(memberAdminService.unbindIdentity(req.getMemberId(), req.getIdentityId()));
    }

    /** 本人成员 id（suite 会话 userId → gw_member.id；未登录由 requireLogin 步拦截，此处防御性兜底）。 */
    private long selfMemberId() {
        AdminSession session = ZoneSecurityContext.currentUser(AdminSession.class);
        if (session == null || session.userId() == null) {
            throw new ZoneBusinessException(BusinessError.UNAUTHORIZED, "未登录或会话已过期");
        }
        try {
            return Long.parseLong(session.userId());
        } catch (NumberFormatException e) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "会话载荷非法");
        }
    }
}

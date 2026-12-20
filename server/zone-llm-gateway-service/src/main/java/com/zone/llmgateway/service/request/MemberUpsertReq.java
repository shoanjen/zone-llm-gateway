package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 成员创建/更新请求（部分更新语义；password 仅创建/重置路径使用，更新不涉及）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "成员创建/更新请求（部分更新语义）")
public class MemberUpsertReq extends BaseRequest {

    @Schema(description = "成员 id（更新必填，创建留空）")
    private Long id;

    @Size(max = 32, message = "登录账号最长 32 字符")
    @Schema(description = "登录账号（创建必填且不可改）")
    private String username;

    @Schema(description = "姓名")
    private String name;

    @Schema(description = "密码（创建必填；更新路径忽略）")
    private String password;

    @Schema(description = "手机号（账号合并识别键，名册内唯一）")
    private String phone;

    @Schema(description = "邮箱（账号合并识别键，名册内唯一）")
    private String email;

    @Schema(description = "全局角色（PLATFORM_ADMIN/MEMBER/READ_ONLY，缺省 MEMBER）")
    private String globalRole;
}

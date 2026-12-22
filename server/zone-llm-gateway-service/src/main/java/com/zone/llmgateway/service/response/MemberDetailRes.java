package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 成员详情出参（含登录身份清单）。
 */
@Schema(description = "成员详情出参")
public record MemberDetailRes(
            @Schema(description = "成员") MemberRes member,
            @Schema(description = "登录身份清单") List<IdentityRef> loginIdentities,
            @Schema(description = "批 3a：本月用量汇总（成本降序视图的行投影）") MemberUsageRowRes usageSummary,
            @Schema(description = "批 3a：名下密钥用量与限额明细") List<KeyUsageRowRes> keys) {

    /**
     * 登录身份投影。
     */
    @Schema(description = "登录身份投影")
    public record IdentityRef(
            @Schema(description = "登录身份 id") Long id,
            @Schema(description = "来源") String source,
            @Schema(description = "外部用户 id") String externalId,
            @Schema(description = "外部侧姓名") String displayName) {
    }
}

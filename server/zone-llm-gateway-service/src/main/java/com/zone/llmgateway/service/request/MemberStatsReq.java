package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 成员维度统计请求（批 3a US1）：区间 + 可选团队过滤（管理员按团队筛，非 RBAC 范围——范围由 actor 裁决）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "成员维度统计请求")
public class MemberStatsReq extends RangeReq {

    @Schema(description = "可选：限定团队 id（平台管理员筛选用；越权团队返回空）")
    private Long teamId;
}

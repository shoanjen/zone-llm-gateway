package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 密钥维度明细分页请求（批 3a US1 FR-017）：区间 + 可选成员/应用过滤，服务端分页。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "密钥维度明细分页请求")
public class KeyStatsPageReq extends PageReq {

    @Size(max = 10, message = "from 须为 yyyy-MM-dd")
    @Schema(description = "起始日期（yyyy-MM-dd，缺省近 7 天）")
    private String from;
    @Size(max = 10, message = "to 须为 yyyy-MM-dd")
    @Schema(description = "截止日期（yyyy-MM-dd，缺省今日）")
    private String to;

    @Schema(description = "可选：按归属成员过滤")
    private Long memberId;
    @Schema(description = "可选：按应用过滤")
    private Long appId;
}

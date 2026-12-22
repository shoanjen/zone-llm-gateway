package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 成本分摊视图（批 3a US2）：维度行（成本降序）+ 未归因桶（仅平台管理员/只读可见明细行，D9）+ 合计。
 */
@Schema(description = "成本分摊视图")
public record AllocationRes(
        @Schema(description = "分摊行（成本降序）") List<AllocationRowRes> rows,
        @Schema(description = "未归因桶行（团队管理员为 null=并入合计不出行）") AllocationRowRes unattributed,
        @Schema(description = "合计（= 行 + 未归因；占比恒 1）") AllocationRowRes total) {
}

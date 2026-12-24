package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 签发结果判别体（批 3b D5）：mode=ISSUED 等价旧行为；mode=REQUEST 表示转申请。
 */
@Schema(description = "签发结果判别体")
public record IssueOutcomeRes(
        @Schema(description = "ISSUED=即时签发 / REQUEST=已转接入申请") String mode,
        @Schema(description = "即时签发回执（mode=ISSUED 时非空，含一次性明文）") KeyIssuedRes key,
        @Schema(description = "申请单 id（mode=REQUEST 时非空）") Long requestId,
        @Schema(description = "提示文案") String message) {
}

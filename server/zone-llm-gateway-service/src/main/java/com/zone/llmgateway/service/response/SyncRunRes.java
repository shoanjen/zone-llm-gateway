package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 同步报告出参（gw_sync_run 行投影）。
 */
@Schema(description = "通讯录同步报告")
public record SyncRunRes(
            @Schema(description = "同步 id") Long id,
            @Schema(description = "来源") String sourceType,
            @Schema(description = "触发方式（MANUAL/SCHEDULED）") String triggerType,
            @Schema(description = "状态（OK/PARTIAL/FAILED）") String status,
            @Schema(description = "部门新增") int deptAdded,
            @Schema(description = "部门停用") int deptDisabled,
            @Schema(description = "成员新增") int memberAdded,
            @Schema(description = "成员更新") int memberUpdated,
            @Schema(description = "成员离职停用") int memberDisabled,
            @Schema(description = "密钥联动停用") int keysDisabled,
            @Schema(description = "摘要/失败原因") String message,
            @Schema(description = "开始时间") String startedAt,
            @Schema(description = "结束时间") String finishedAt) {
}

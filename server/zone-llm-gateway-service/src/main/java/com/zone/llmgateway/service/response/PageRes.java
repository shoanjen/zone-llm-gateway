package com.zone.llmgateway.service.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 分页返回体（应用层契约；JSON 形状 records/total 与既有前端契约一致）。
 */
@Schema(description = "分页返回体（records/total 与前端契约一致）")
public record PageRes<T>(
            @Schema(description = "当前页数据") List<T> records,
            @Schema(description = "总条数") long total) {
}

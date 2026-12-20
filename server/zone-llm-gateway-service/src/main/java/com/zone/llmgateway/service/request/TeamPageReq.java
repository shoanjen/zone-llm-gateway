package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.llmgateway.service.request.PageReq;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 团队分页请求（keyword 模糊命中 code/name）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "团队分页请求")
public class TeamPageReq extends PageReq {

    @Schema(description = "关键字（编码/名称模糊）")
    private String keyword;
}

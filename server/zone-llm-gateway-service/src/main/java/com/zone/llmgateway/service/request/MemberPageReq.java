package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.zone.llmgateway.service.request.PageReq;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 成员分页请求（keyword 模糊命中 username/name/phone/email；status/teamId 可选过滤）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "成员分页请求")
public class MemberPageReq extends PageReq {

    @Schema(description = "关键字")
    private String keyword;

    @Schema(description = "状态过滤（1 启用 0 停用）")
    private Integer status;

    @Schema(description = "团队 id 过滤")
    private Long teamId;
}

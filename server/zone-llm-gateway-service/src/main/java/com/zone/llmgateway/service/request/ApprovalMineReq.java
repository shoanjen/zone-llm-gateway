package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 我的申请分页请求（批 3b）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "我的申请分页请求")
public class ApprovalMineReq extends PageReq {
}

package com.zone.llmgateway.service.request;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 审计日志分页（保留 1 年，倒序）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AuditPageReq extends PageReq {
}

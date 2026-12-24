package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.valueobject.ApprovalStatus;

import java.util.List;

/**
 * 申请单范围查询（批 3b）：团队集合为 null＝平台全量；type/status 为 null＝不过滤。
 *
 * @param teamIds 管辖团队 id 集合（null=全量）
 * @param type    类型字面量（KEY_ISSUE/QUOTA_INCREASE，null=全部）
 * @param status  状态（null=全部）
 * @param page    页码（1 起）
 * @param size    每页条数
 */
public record ApprovalQuery(List<Long> teamIds, String type, ApprovalStatus status, long page, long size) {
}

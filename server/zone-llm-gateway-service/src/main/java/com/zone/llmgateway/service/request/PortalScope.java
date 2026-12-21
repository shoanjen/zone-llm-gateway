package com.zone.llmgateway.service.request;

import java.util.List;

/**
 * 门户操作者范围（US5）：成员 id + 所属团队集合（web 层自会话解析后传入，服务保持无状态可测）。
 */
public record PortalScope(long memberId, List<Long> teamIds) {

    public PortalScope {
        teamIds = teamIds == null ? List.of() : List.copyOf(teamIds);
    }
}

package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 团队（成员与项目的分组单位；同步团队 source+external_id 幂等锚点）。
 * 删除守卫（有项目/成员不可删）与默认团队保护由应用服务执行。
 */
@Data
public class Team {

    /** 来源：本地创建（同步不触碰）。 */
    public static final String SOURCE_LOCAL = "LOCAL";

    private Long id;

    private String code;
    private String name;
    /** 1启用 0停用（同步发现部门消失时置 0） */
    private Integer status;
    private String source;
    /** 外部部门稳定 id（LOCAL 为 NULL） */
    private String externalId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // ===== 业务规则 =====

    public boolean isActive() {
        return status != null && status == 1;
    }

    public void disable() {
        this.status = 0;
    }

    public void enable() {
        this.status = 1;
    }
}

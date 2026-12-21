package com.zone.llmgateway.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 通讯录同步历史（手动/周期同步的报告落库，可审计）。
 */
@Data
public class SyncRun {

    /** 触发方式：手动。 */
    public static final String TRIGGER_MANUAL = "MANUAL";
    /** 触发方式：周期调度。 */
    public static final String TRIGGER_SCHEDULED = "SCHEDULED";

    /** 结果：成功。 */
    public static final String STATUS_OK = "OK";
    /** 结果：部分成功。 */
    public static final String STATUS_PARTIAL = "PARTIAL";
    /** 结果：失败。 */
    public static final String STATUS_FAILED = "FAILED";

    private Long id;

    private String sourceType;
    private String triggerType;
    private String status;
    private Integer deptAdded = 0;
    private Integer deptDisabled = 0;
    private Integer memberAdded = 0;
    private Integer memberUpdated = 0;
    private Integer memberDisabled = 0;
    private Integer keysDisabled = 0;
    private String message;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
}

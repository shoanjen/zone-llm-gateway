package com.zone.llmgateway.service.request;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 调用日志分页查询（多维过滤，status=success|failed）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class LogPageReq extends PageReq {

    private Long appId;
    private String alias;
    private Long channelId;
    private String status;
    private String traceId;
    private LocalDateTime start;
    private LocalDateTime end;
}

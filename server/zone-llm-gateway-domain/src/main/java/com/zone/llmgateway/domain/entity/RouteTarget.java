package com.zone.llmgateway.domain.entity;

import lombok.Data;

/**
 * 路由候选（容灾链节点）。
 */
@Data
public class RouteTarget {

    private Long id;

    private Long routeId;
    private Long channelId;
    private Long modelId;
    /**
     * 小者先试
     */
    private Integer priority;
    /**
     * 同 priority 内加权随机
     */
    private Integer weight;
    /**
     * 1=跨模型降级候选
     */
    private Integer degraded;
    private Integer enabled;
}

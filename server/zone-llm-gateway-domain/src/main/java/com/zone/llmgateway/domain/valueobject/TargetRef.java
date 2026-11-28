package com.zone.llmgateway.domain.valueobject;

import com.zone.llmgateway.domain.entity.Model;
import com.zone.llmgateway.domain.entity.RouteTarget;

/**
 * 路由候选引用：目标（priority/weight/degraded）+ 指向的模型与渠道视图。
 */
public record TargetRef(RouteTarget target, Model model, ChannelView channel) {
}

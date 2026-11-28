package com.zone.llmgateway.domain.valueobject;

import com.zone.llmgateway.domain.entity.Route;

import java.util.List;

/**
 * 路由领域视图：启用路由 + 其启用候选（已按 priority 升序、过滤缺模型/缺渠道）。
 */
public record RouteView(Route route, List<TargetRef> targets) {
}

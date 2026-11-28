package com.zone.llmgateway.service.request;

import com.zone.llmgateway.domain.entity.RouteTarget;
import com.zone.middleware.common.request.BaseRequest;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 路由整链编辑：以提交候选全量替换（priority/weight/degraded 语义由服务端归一）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RouteTargetsReq extends BaseRequest {

    @NotNull(message = "routeId 必填")
    private Long routeId;

    private List<TargetItem> targets;

    public List<RouteTarget> toTargets() {
        List<RouteTarget> out = new java.util.ArrayList<>();
        if (targets == null) return out;
        for (TargetItem t : targets) out.add(t.toTarget());
        return out;
    }

    /**
     * 候选条目（channelId/modelId 必填；priority/weight 缺省由服务端兜底）。
     */
    @Data
    public static class TargetItem {
        @NotNull(message = "channelId 必填")
        private Long channelId;
        @NotNull(message = "modelId 必填")
        private Long modelId;
        private Integer priority;
        private Integer weight;
        private Boolean degraded;

        public RouteTarget toTarget() {
            RouteTarget r = new RouteTarget();
            r.setChannelId(channelId);
            r.setModelId(modelId);
            r.setPriority(priority);
            r.setWeight(weight);
            r.setDegraded(degraded != null && degraded ? 1 : 0);
            return r;
        }
    }
}

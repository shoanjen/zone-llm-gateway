package com.zone.llmgateway.service.request;

import io.swagger.v3.oas.annotations.media.Schema;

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
@Schema(description = "路由候选整链替换请求（全量覆盖，先删后插）")
public class RouteTargetsReq extends BaseRequest {

    @NotNull(message = "routeId 必填")
    @Schema(description = "路由 id")
    private Long routeId;

    @Schema(description = "候选列表（全量替换）")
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
    @Schema(description = "容灾候选条目")
    public static class TargetItem {
        @NotNull(message = "channelId 必填")
        @Schema(description = "渠道 id")
        private Long channelId;
        @NotNull(message = "modelId 必填")
        @Schema(description = "渠道模型 id")
        private Long modelId;
        @Schema(description = "优先级（小者先试）")
        private Integer priority;
        @Schema(description = "组内加权随机权重")
        private Integer weight;
        @Schema(description = "是否降级候选")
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

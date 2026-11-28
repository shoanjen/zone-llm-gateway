package com.zone.llmgateway.domain.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 路由候选选择纯函数测试（spec llm-routing R1：优先级顺序 / 拉黑跳过 / 网开一面 / 加权分流 / maxFailover）。
 */
class RouteSelectorTest {

    private RouteSelector.Candidate c(long id, int priority, int weight) {
        return new RouteSelector.Candidate(1L, id, "ch-" + id, id * 10, "model-" + id, priority, weight, false);
    }

    @Test
    void plan_shouldOrderByPriority() {
        List<RouteSelector.Candidate> plan = RouteSelector.plan(
                List.of(c(1, 200, 100), c(2, 100, 100), c(3, 300, 100)), x -> false, 0);
        assertEquals(List.of("ch-2", "ch-1", "ch-3"), plan.stream().map(RouteSelector.Candidate::channelCode).toList());
    }

    @Test
    void plan_shouldSkipBlacklisted() {
        List<RouteSelector.Candidate> plan = RouteSelector.plan(
                List.of(c(1, 100, 100), c(2, 200, 100), c(3, 300, 100)),
                cand -> cand.channelId() == 2L, 0);
        assertEquals(List.of("ch-1", "ch-3"), plan.stream().map(RouteSelector.Candidate::channelCode).toList());
    }

    @Test
    void plan_allSkipped_shouldReturnEmpty_forCallerToWiden() {
        // 纯函数不再内置兜底：全跳过返回空，"网开一面"由引擎以放宽谓词二次调用实现
        List<RouteSelector.Candidate> plan = RouteSelector.plan(
                List.of(c(1, 100, 100), c(2, 200, 100)), cand -> true, 0);
        assertEquals(0, plan.size());
        // 调用方放宽谓词后可再取全部候选
        List<RouteSelector.Candidate> widened = RouteSelector.plan(
                List.of(c(1, 100, 100), c(2, 200, 100)), cand -> false, 0);
        assertEquals(2, widened.size());
    }

    @Test
    void plan_shouldRespectMaxFailover() {
        List<RouteSelector.Candidate> plan = RouteSelector.plan(
                List.of(c(1, 100, 100), c(2, 200, 100), c(3, 300, 100), c(4, 400, 100), c(5, 500, 100)),
                x -> false, 3);
        assertEquals(3, plan.size());
    }

    @Test
    void weightedPick_shouldDistributeByWeight() {
        List<RouteSelector.Candidate> group = List.of(c(1, 100, 100), c(2, 100, 300));
        AtomicInteger first = new AtomicInteger();
        int runs = 4000;
        for (int i = 0; i < runs; i++) {
            if (RouteSelector.weightedPick(group).channelId() == 1L) {
                first.incrementAndGet();
            }
        }
        double share = (double) first.get() / runs;
        assertTrue(share > 0.20 && share < 0.40, "weight 1:3 分流，实测占比 " + share);
    }

    @Test
    void plan_emptyCandidates_shouldReturnEmpty() {
        assertEquals(0, RouteSelector.plan(new ArrayList<>(), x -> false, 0).size());
        assertEquals(0, RouteSelector.plan(null, x -> false, 0).size());
    }
}

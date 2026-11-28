package com.zone.llmgateway.domain.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 路由候选选择（spec llm-routing R1）：纯函数实现，便于单测。
 * - 按 priority 升序分组，组内 weight 加权随机取一，生成尝试序列；
 * - 跳过被谓词过滤的候选（拉黑/禁用/待配置）；
 * - 全部被跳过时对过滤网开一面再生成一次（降级重试标记）。
 */
public final class RouteSelector {

    private RouteSelector() {
    }

    /**
     * @param candidates  别名的全部启用候选
     * @param skip        返回 true 的候选被跳过（拉黑/禁用/待配置等，语义由调用方定义）
     * @param maxFailover 单请求最大尝试候选数（0=不限）
     * @return 尝试序列（每优先级组一个代表候选，按组序排列）；全部被跳过返回空列表，
     * "网开一面"放宽语义由调用方（引擎）以更宽谓词二次调用实现
     */
    public static List<Candidate> plan(List<Candidate> candidates, java.util.function.Predicate<Candidate> skip, int maxFailover) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<Candidate> attempt = planOnce(candidates, skip);
        if (maxFailover > 0 && attempt.size() > maxFailover) {
            attempt = attempt.subList(0, maxFailover);
        }
        return attempt;
    }

    private static List<Candidate> planOnce(List<Candidate> candidates, java.util.function.Predicate<Candidate> skip) {
        Map<Integer, List<Candidate>> byPriority = new TreeMap<>();
        for (Candidate c : candidates) {
            if (!skip.test(c)) {
                byPriority.computeIfAbsent(c.priority(), k -> new ArrayList<>()).add(c);
            }
        }
        List<Candidate> out = new ArrayList<>();
        for (List<Candidate> group : byPriority.values()) {
            Candidate picked = weightedPick(group);
            if (picked != null) {
                out.add(picked);
            }
        }
        return out;
    }

    /**
     * 组内按 weight 加权随机。
     */
    static Candidate weightedPick(List<Candidate> group) {
        int total = group.stream().mapToInt(c -> Math.max(c.weight(), 0)).sum();
        if (total <= 0) {
            return group.get(ThreadLocalRandom.current().nextInt(group.size()));
        }
        int r = ThreadLocalRandom.current().nextInt(total);
        int acc = 0;
        for (Candidate c : group) {
            acc += Math.max(c.weight(), 0);
            if (r < acc) {
                return c;
            }
        }
        return group.get(group.size() - 1);
    }

    public record Candidate(Long routeId, Long channelId, String channelCode, Long modelId, String upstreamModel,
                            int priority, int weight, boolean degraded) {
    }
}

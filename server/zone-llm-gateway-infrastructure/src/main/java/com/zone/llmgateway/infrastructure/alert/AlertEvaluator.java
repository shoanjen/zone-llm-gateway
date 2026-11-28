package com.zone.llmgateway.infrastructure.alert;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.entity.Notification;
import com.zone.llmgateway.domain.repository.NotificationRepository;
import com.zone.llmgateway.domain.repository.QuotaUsageRepository;
import com.zone.llmgateway.domain.service.MeterWindow;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAppDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwAppMapper;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 告警评估器（FR-23 / spec usage-governance R9）：30s 周期评估
 * 配额用量 ≥80% 与 5min 错误率超阈值两类规则（渠道类告警在拉黑/402 时即时触发）；
 * 去重窗口默认 10 分钟（Redis SETNX，不可用降级本地）。
 */
@Service
@RequiredArgsConstructor
public class AlertEvaluator {

    private final GwAppMapper appMapper;
    private final QuotaUsageRepository quotaUsageRepository;
    private final NotificationRepository notificationRepository;
    private final MeterWindow meterWindow;
    private final GatewayProperties props;
    private final Map<String, Long> localDedupe = new ConcurrentHashMap<>();
    @Autowired(required = false)
    private StringRedisTemplate redis;

    @Scheduled(fixedDelayString = "${llm-gateway.alert.eval-interval-ms:30000}", initialDelay = 60_000)
    public void evaluate() {
        try {
            evaluateQuota();
            evaluateErrorRate();
        } catch (Exception e) {
            ZoneLog.warn("AlertEvaluator", "evaluate", "告警评估异常: {}", e.toString());
        }
    }

    private void evaluateQuota() {
        double ratio = props.getAlert().getQuotaUsageRatio();
        for (GwAppDO app : appMapper.selectList(null)) {
            if (app.getStatus() == null || app.getStatus() != 1) {
                continue;
            }
            if (app.getDailyTokenQuota() != null && app.getDailyTokenQuota() > 0) {
                long used = quotaUsageRepository.usedOf(app.getId(), QuotaUsageRepository.PERIOD_TYPE_DAY);
                if ((double) used / app.getDailyTokenQuota() >= ratio) {
                    notifyDedupe(new AlertNotice("quota_usage", "app_quota_day:" + app.getId(), "warning",
                            "应用日配额预警",
                            String.format("应用 %s 日配额用量 %.0f%%（%d / %d tokens）",
                                    app.getName(), 100.0 * used / app.getDailyTokenQuota(), used, app.getDailyTokenQuota()),
                            "app", String.valueOf(app.getId())));
                }
            }
            if (app.getMonthlyTokenQuota() != null && app.getMonthlyTokenQuota() > 0) {
                long used = quotaUsageRepository.usedOf(app.getId(), QuotaUsageRepository.PERIOD_TYPE_MON);
                if ((double) used / app.getMonthlyTokenQuota() >= ratio) {
                    notifyDedupe(new AlertNotice("quota_usage", "app_quota_mon:" + app.getId(), "warning",
                            "应用月配额预警",
                            String.format("应用 %s 月配额用量 %.0f%%（%d / %d tokens）",
                                    app.getName(), 100.0 * used / app.getMonthlyTokenQuota(), used, app.getMonthlyTokenQuota()),
                            "app", String.valueOf(app.getId())));
                }
            }
        }
    }

    private void evaluateErrorRate() {
        long total = meterWindow.requests5m();
        if (total < 20) {
            return; // 样本不足不告警
        }
        double rate = meterWindow.errorRate5m();
        if (rate >= props.getAlert().getErrorRateThreshold()) {
            notifyDedupe(new AlertNotice("high_error_rate", "gateway:" + (System.currentTimeMillis() / 300_000), "critical",
                    "网关错误率告警",
                    String.format("最近 5 分钟错误率 %.0f%%（样本 %d）超过阈值 %.0f%%",
                            rate * 100, total, props.getAlert().getErrorRateThreshold() * 100),
                    "gateway", "self"));
        }
    }

    private void notifyDedupe(AlertNotice notice) {
        if (!tryDedupe(notice.dedupeCompositeKey())) {
            return;
        }
        notificationRepository.record(notice.toNotification());
        ZoneLog.info("AlertEvaluator", "notifyDedupe", "生成告警 [{}] {}", notice.type(), notice.content());
    }

    private boolean tryDedupe(String key) {
        if (redis != null) {
            try {
                Boolean ok = redis.opsForValue().setIfAbsent("lg:alert:" + key, "1",
                        Duration.ofSeconds(props.getAlert().getDedupeTtlSec()));
                return Boolean.TRUE.equals(ok);
            } catch (Exception ignore) {
                // 降级本地
            }
        }
        long now = System.currentTimeMillis();
        Long until = localDedupe.get(key);
        if (until != null && until > now) {
            return false;
        }
        localDedupe.put(key, now + props.getAlert().getDedupeTtlSec() * 1000L);
        return true;
    }

    /**
     * 告警通知草稿（入参对象化；dedupeKey 参与去重键）。
     */
    private record AlertNotice(String type, String dedupeKey, String level, String title, String content,
                               String resourceType, String resourceId) {
        String dedupeCompositeKey() {
            return type + ":" + dedupeKey;
        }

        Notification toNotification() {
            Notification n = new Notification();
            n.setType(type);
            n.setLevel(level);
            n.setTitle(title);
            n.setContent(content);
            n.setResourceType(resourceType);
            n.setResourceId(resourceId);
            return n;
        }
    }
}

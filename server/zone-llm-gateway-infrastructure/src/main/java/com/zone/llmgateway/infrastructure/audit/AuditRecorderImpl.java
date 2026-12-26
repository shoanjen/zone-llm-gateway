package com.zone.llmgateway.infrastructure.audit;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.entity.AuditRecord;
import com.zone.llmgateway.domain.gateway.AuditSink;
import com.zone.llmgateway.domain.repository.AdminAuditRepository;
import com.zone.llmgateway.domain.valueobject.AuditEntry;
import com.zone.llmgateway.infrastructure.persistence.translator.GwAdminAuditTranslator;
import com.zone.middleware.log.ZoneLog;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 审计发射实现（批 4 T007，MeterCollector 同构）：AuditEntry → 有界队列（满即丢弃计数）→
 * 虚拟线程微批落库 gw_admin_audit。审计故障不阻断业务（FR-004）：落库异常仅留痕丢弃。
 * enabled=false：投递仍被计数（droppedCount 口径），不落库——离线/排障位。
 */
@Service
public class AuditRecorderImpl implements AuditSink {

    private final AdminAuditRepository repository;
    private final GatewayProperties props;
    private final BlockingQueue<AuditEntry> queue;
    private volatile boolean running = true;
    private final AtomicLong droppedCount = new AtomicLong();

    public AuditRecorderImpl(AdminAuditRepository repository, GatewayProperties props) {
        this.repository = repository;
        this.props = props;
        this.queue = new ArrayBlockingQueue<>(Math.max(props.getAudit().getQueueCapacity(), 1));
    }

    @PostConstruct
    public void start() {
        Thread.ofVirtual().name("audit-recorder").start(this::drainLoop);
    }

    @PreDestroy
    public void stop() {
        running = false;
        drainRemaining();
    }

    @Override
    public void record(AuditEntry entry) {
        if (!props.getAudit().isEnabled()) {
            droppedCount.incrementAndGet();
            return;
        }
        if (!queue.offer(entry)) {
            long dropped = droppedCount.incrementAndGet();
            if (dropped % 100 == 1) {
                ZoneLog.warn("AuditRecorderImpl", "record", "审计队列已满，累计丢弃 {} 条（见监控快照 droppedAudits）", dropped);
            }
        }
    }

    @Override
    public long droppedCount() {
        return droppedCount.get();
    }

    private void drainLoop() {
        List<AuditEntry> batch = new ArrayList<>(props.getAudit().getBatchSize());
        while (running) {
            try {
                AuditEntry first = queue.poll(props.getAudit().getFlushIntervalMs(), TimeUnit.MILLISECONDS);
                if (first == null) {
                    continue;
                }
                batch.add(first);
                queue.drainTo(batch, props.getAudit().getBatchSize() - 1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            flushBatch(batch);
        }
    }

    /** 落库一批（异常仅留痕丢弃——审计故障不拖垮业务）。包内可见供单测直调。 */
    void flushBatch(List<AuditEntry> batch) {
        if (batch.isEmpty()) {
            return;
        }
        try {
            List<AuditRecord> rows = batch.stream()
                    .map(GwAdminAuditTranslator::toRecord).toList();
            repository.batchInsert(rows);
        } catch (Exception e) {
            droppedCount.addAndGet(batch.size());
            ZoneLog.error("AuditRecorderImpl", "flushBatch", "审计微批落库失败，丢弃 {} 条: {}", batch.size(), e.toString());
        } finally {
            batch.clear();
        }
    }

    /** 停机排空：把队列剩余条目同步落库后返回（保证 stop 返回后无残留）。包内可见供单测直调。 */
    void drainRemaining() {
        List<AuditEntry> batch = new ArrayList<>(props.getAudit().getBatchSize());
        queue.drainTo(batch, props.getAudit().getQueueCapacity());
        flushBatch(batch);
    }

    /** 测试与装配用：当前队列内条数 */
    int queued() {
        return queue.size();
    }
}

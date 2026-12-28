package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.domain.entity.AuditRecord;
import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.repository.AdminAuditRepository;
import com.zone.llmgateway.domain.repository.AuditPageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.llmgateway.service.request.AuditPageReq;
import com.zone.llmgateway.service.response.AuditDetailRes;
import com.zone.llmgateway.service.response.AuditRowRes;
import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.service.AuditQueryService;
import com.zone.middleware.common.error.BusinessError;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 审计查询用例实现（批 4 US2）：窗口裁决（缺省近 7 天/上限 92 天）、size 钳 100、
 * 行映射（列表摘要≤120/明细全文）、导出 5 万护栏。
 */
@Service
@RequiredArgsConstructor
public class AuditQueryServiceImpl implements AuditQueryService {

    /** 跨度上限（天） */
    private static final long MAX_SPAN_DAYS = 92;
    /** 缺省回看窗口（天） */
    private static final long DEFAULT_SPAN_DAYS = 7;
    /** 列表摘要上限 */
    private static final int BRIEF_CHARS = 120;
    /** 导出行数护栏 */
    private static final long EXPORT_ROW_GUARD = 50_000;
    /** size 钳制 */
    private static final long SIZE_CLAMP = 100;

    private final AdminAuditRepository auditRepository;
    private final GatewayProperties props;

    @Override
    public PageRes<AuditRowRes> page(AuditPageReq req) {
        return guard("page", () -> {
            PageResult<AuditRecord> p = auditRepository.pageByFilter(toQuery(req));
            return new PageRes<>(p.records().stream().map(AuditQueryServiceImpl::toRow).toList(), p.total());
        });
    }

    @Override
    public AuditDetailRes detail(Long id) {
        return guard("detail", () -> {
            AuditRecord r = auditRepository.findById(id);
            if (r == null) {
                throw new ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "审计行不存在: " + id);
            }
            return new AuditDetailRes(r.getId(), r.getCreatedAt(), r.getActorMemberId(), r.getActorName(),
                    r.getActorKind(), r.getAction(), r.getResourceType(), r.getResourceId(),
                    r.getSummary(), r.getResult(), r.getCode(), r.getClientIp(), r.getTraceId(), r.getReqId());
        });
    }

    @Override
    public List<AuditRowRes> exportRows(AuditPageReq req) {
        return guard("exportRows", () -> {
            AuditPageQuery q = toQuery(req);
            long total = auditRepository.countByIdRange(q.from(), q.to());
            if (total > EXPORT_ROW_GUARD) {
                throw new ZoneBusinessException(BusinessError.PARAM_INVALID,
                        "导出范围行数 " + total + " 超过上限 " + EXPORT_ROW_GUARD + "，请缩小时间范围");
            }
            PageResult<AuditRecord> p = auditRepository.pageByFilter(q);
            return p.records().stream().map(AuditQueryServiceImpl::toRow).toList();
        });
    }

    @Override
    public byte[] exportCsv(AuditPageReq req) {
        return guard("exportCsv", () -> {
            List<AuditRowRes> rows = exportRows(req);
            StringBuilder sb = new StringBuilder("\ufeff时间,操作者,身份,动作,资源类型,资源定位,结果,失败码,traceId,摘要\n");
            for (AuditRowRes r : rows) {
                sb.append(csv(r.createdAt() == null ? "" : r.createdAt().toString())).append(',')
                        .append(csv(r.actorName())).append(',')
                        .append(csv(r.actorKind())).append(',')
                        .append(csv(r.action())).append(',')
                        .append(csv(r.resourceType())).append(',')
                        .append(csv(r.resourceId())).append(',')
                        .append(csv(r.result())).append(',')
                        .append(csv(r.code())).append(',')
                        .append(csv(r.traceId())).append(',')
                        .append(csv(r.summaryBrief())).append('\n');
            }
            return sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        });
    }

    @Override
    public long purgeExpired() {
        return guard("purgeExpired", () -> {
            int days = Math.max(props.getAudit().getRetentionDays(), 7);   // 下限护栏：防误设 0 即清空
            LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
            long total = 0;
            long batch;
            while ((batch = auditRepository.deleteOlderBatch(cutoff, 5000)) > 0) {
                total += batch;
            }
            if (total > 0) {
                ZoneLog.info("AuditQueryServiceImpl", "purgeExpired", "审计保留期清理完成：共 {} 条（保留 {} 天）", total, days);
            }
            return total;
        });
    }

    private static String csv(String v) {
        String s = v == null ? "" : v;
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? '"' + s.replace("\"", "\"\"") + '"' : s;
    }

    /** 窗口与筛选装配：from/to 缺省、跨度裁决、size 钳制、空白筛选拉平。 */
    private AuditPageQuery toQuery(AuditPageReq req) {
        LocalDateTime to = req.getTo() == null ? LocalDateTime.now() : req.getTo();
        LocalDateTime from = req.getFrom() == null ? to.minusDays(DEFAULT_SPAN_DAYS) : req.getFrom();
        if (from.isAfter(to)) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "起始时间晚于截止时间");
        }
        if (java.time.Duration.between(from, to).toDays() > MAX_SPAN_DAYS) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID,
                    "查询跨度不得超过 " + MAX_SPAN_DAYS + " 天（当前窗口过大，请缩小范围）");
        }
        return new AuditPageQuery(from, to,
                blankToNull(req.getActor()), blankToNull(req.getAction()),
                blankToNull(req.getResourceType()), blankToNull(req.getResourceId()),
                blankToNull(req.getResult()), blankToNull(req.getKeyword()),
                req.getPage(), Math.min(Math.max(req.getSize(), 1), SIZE_CLAMP));
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static AuditRowRes toRow(AuditRecord r) {
        String summary = r.getSummary() == null ? "" : r.getSummary().replace('\n', ' ');
        return new AuditRowRes(r.getId(), r.getCreatedAt(), r.getActorName(), r.getActorKind(),
                r.getActorMemberId(), r.getAction(), r.getResourceType(), r.getResourceId(),
                summary.length() <= BRIEF_CHARS ? summary : summary.substring(0, BRIEF_CHARS),
                r.getResult(), r.getCode(), r.getTraceId());
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（与 impl 家族 guard 同款）。 */
    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }
}

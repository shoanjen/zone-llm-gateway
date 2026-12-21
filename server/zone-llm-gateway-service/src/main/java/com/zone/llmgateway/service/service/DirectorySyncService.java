package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.response.PageRes;
import com.zone.llmgateway.service.response.SyncRunRes;

import java.util.List;

/**
 * 通讯录同步用例契约（US6，FR-028~FR-031）：全量比对——部门→团队（source+external_id 幂等锚点）、
 * 成员→登录身份→团队归属重建、离职→停用级联停密钥、本地创建不受影响；报告落 gw_sync_run。
 */
public interface DirectorySyncService {

    /**
     * 执行一次全量同步（手动触发；周期调度经 {@link #syncDueSources()} 走同一入口）。
     *
     * @param sourceType 身份源类型
     * @param manual     true=手动（报告 trigger_type=MANUAL）
     * @return 同步报告
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 身份源未配置/不可用（IDENTITY_SOURCE_UNAVAILABLE/BIZ-7004）
     */
    SyncRunRes sync(String sourceType, boolean manual);

    /**
     * 周期调度入口：逐启用身份源读 sync_interval_minutes，到期即触发（trigger=SCHEDULED）；
     * 单源失败留痕不中断其余源。
     *
     * @return 本轮实际执行的同步报告（未到期/停用/未配置的源不执行不返回）
     */
    List<SyncRunRes> syncDueSources();

    /**
     * 同步历史分页（sourceType 传 null 查全部）。
     *
     * @param sourceType 来源常量或 null
     * @param page       页码
     * @param size       条数
     * @return 报告分页
     */
    PageRes<SyncRunRes> syncRunsPage(String sourceType, long page, long size);
}

package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.response.MonitorSnapshotRes;

/**
 * MonitorAppService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface MonitorAppService {

    /**
     * 监控快照：读进程内实时窗口（60s QPM/5min 请求量与错误率）与渠道健康滑动窗。
     *
     * @return 快照（Dashboard 5s 轮询消费）
     */
    MonitorSnapshotRes snapshot();
}

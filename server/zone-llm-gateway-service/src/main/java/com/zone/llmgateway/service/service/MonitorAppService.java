package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.response.MonitorSnapshotRes;

/**
 * MonitorAppService 用例契约（接口与实现分离；出参一律 Res，模板手册 §5.4）。
 */
public interface MonitorAppService {

    MonitorSnapshotRes snapshot();
}

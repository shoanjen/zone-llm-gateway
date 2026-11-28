package com.zone.llmgateway.service.service;

import com.zone.llmgateway.service.request.AuditRecordCmd;

/**
 * 审计落库用例契约：接入层切面采集后经此持久化（适配层不直触仓储，spec FR-12）。
 */
public interface AuditAppService {

    void record(AuditRecordCmd cmd);
}

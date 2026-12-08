package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.valueobject.PipelineContext;
import com.zone.llmgateway.service.request.DataPlaneAuthCmd;

/**
 * 数据面鉴权用例契约（FR-03 / spec data-plane R4）：无效/禁用/过期统一 invalid_api_key（防枚举）。
 * 接口与实现分离：接口在本包、实现在 .impl 子包（对齐模板手册 §5.3）。
 */
public interface DataPlaneAuthService {

    /**
     * 校验并构建调用上下文；失败抛 GatewayException（一律携带 trace_id）。
     *
     * @param cmd 鉴权命令（Bearer 原文/客户端 IP/目标别名）
     * @return 管道调用上下文（traceId 已生成并绑定 ZoneTraceContext）
     * @throws com.zone.llmgateway.domain.GatewayException 密钥无效（invalid_api_key/401）或应用停用（app_disabled/403）
     */
    PipelineContext authenticate(DataPlaneAuthCmd cmd);

    /**
     * 禁用/删除密钥后显式失效缓存（配合 500ms TTL 双保险）。
     *
     * @param saltedKeyHash 密钥哈希缓存键
     */
    void invalidateByHash(String saltedKeyHash);
}

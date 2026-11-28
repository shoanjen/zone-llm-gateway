package com.zone.llmgateway.domain.gateway;

import java.util.List;

/**
 * 管理面 CORS 白名单提供者（防腐接口）：运行期白名单由外部配置源（Nacos）动态推送，
 * web 层 CorsFilter 每请求读取；实现落 infrastructure（NacosCorsPolicyHolder），
 * 兜底语义 = 配置中心不可用时以本地 yml 默认值运行（fail-safe）。
 */
public interface CorsPolicyProvider {

    /**
     * @return 当前生效的管理面允许 origin 列表（整表原子视图，不可变，永不返回 null/空列表）
     */
    List<String> allowedOrigins();
}

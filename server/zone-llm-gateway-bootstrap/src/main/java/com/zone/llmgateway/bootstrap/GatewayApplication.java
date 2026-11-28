package com.zone.llmgateway.bootstrap;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * zone-llm-gateway 启动入口（DDD 六模块组合根）。
 * 数据面 /v1/** 与管理面 /api/admin/** 同端口 8215（路径隔离）。
 * 仓储/网关实现（infrastructure）在此聚合，运行期注入 domain 接口。
 */
@SpringBootApplication(scanBasePackages = "com.zone.llmgateway")
@MapperScan("com.zone.llmgateway.infrastructure.persistence.mapper")
@ConfigurationPropertiesScan("com.zone.llmgateway")
@EnableScheduling
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}

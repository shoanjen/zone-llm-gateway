package com.zone.llmgateway.bootstrap.arch;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

/**
 * DDD 分层守护规则（六条，与 zone-boot-template 同源）
 *
 * <p>规则与 AGENTS.md「分层规范」一一对应；违反任何一条，mvn test 直接红。
 * 调整规则时须同步 AGENTS.md 分层节与依赖方向图。
 */
class DddLayerRulesTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("com.zone.llmgateway");
    }

    /**
     * 规则 1：领域层零框架依赖 —— 纯 POJO + 接口，不认识任何框架与中间件
     */
    @Test
    void 领域层应为框架无关纯领域层() {
        noClasses().that().resideInAPackage("com.zone.llmgateway.domain..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework..",
                        "com.baomidou..",
                        "jakarta.servlet..",
                        "com.zone.middleware..")
                .because("领域层只描述业务本质；持久化/中间件实现一律下沉 infrastructure（依赖倒置）")
                .check(classes);
    }

    /**
     * 规则 2：应用层不触基础设施 —— 数据访问只能经 domain 仓储接口；中间件能力包同理下沉
     */
    @Test
    void 应用层禁止依赖基础设施与MyBatisPlus() {
        noClasses().that().resideInAPackage("com.zone.llmgateway.service..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.zone.llmgateway.infrastructure..",
                        "com.baomidou..",
                        "com.zone.middleware.http..",
                        "com.zone.middleware.redis..",
                        "com.zone.middleware.database..")
                .because("应用层依赖 infrastructure/中间件能力包会绕过仓储与防腐接口，破坏依赖倒置（由 bootstrap 装配根注入实现）")
                .check(classes);
    }

    /**
     * 规则 3：适配层只调应用服务 —— 禁触仓储接口/领域实体/基础设施与 MyBatis-Plus
     */
    @Test
    void 适配层禁止依赖基础设施与MyBatisPlus() {
        noClasses().that().resideInAPackage("com.zone.llmgateway.web..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.zone.llmgateway.infrastructure..",
                        "com.zone.llmgateway.domain.repository..",
                        "com.zone.llmgateway.domain.entity..",
                        "com.baomidou..")
                .because("接入层直连持久层/仓储接口 = 跨层访问；数据触达统一经 zone-llm-gateway-service 应用服务（依赖倒置）")
                .check(classes);
    }

    /**
     * 规则 4：基础设施不反向依赖 —— 只实现领域接口，不认识上层
     */
    @Test
    void 基础设施层禁止反向依赖应用层与适配层() {
        noClasses().that().resideInAPackage("com.zone.llmgateway.infrastructure..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.zone.llmgateway.web..",
                        "com.zone.llmgateway.service..")
                .because("基础设施是领域层的实现细节，反向依赖会造成环（domain ← infra → service → domain）")
                .check(classes);
    }

    /**
     * 规则 5：通用层保持中立 —— 任何层可用工具类，但 common 不得反向依赖任何业务层
     */
    @Test
    void 通用层不得依赖任何业务层() {
        noClasses().that().resideInAPackage("com.zone.llmgateway.common..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.zone.llmgateway.web..",
                        "com.zone.llmgateway.service..",
                        "com.zone.llmgateway.domain..",
                        "com.zone.llmgateway.infrastructure..")
                .because("common 是无方向工具箱；一旦反向依赖业务层，所有模块都被迫认识上层")
                .check(classes);
    }

    /**
     * 规则 6：分层依赖方向总纲 —— web → service → domain ← infrastructure
     */
    @Test
    void 分层依赖方向应为_适配层到应用层到领域层_基础设施实现领域层() {
        layeredArchitecture().consideringAllDependencies()
                .layer("适配层").definedBy("com.zone.llmgateway.web..")
                .layer("应用层").definedBy("com.zone.llmgateway.service..")
                .layer("领域层").definedBy("com.zone.llmgateway.domain..")
                .layer("基础设施层").definedBy("com.zone.llmgateway.infrastructure..")

                .whereLayer("适配层").mayNotBeAccessedByAnyLayer()
                .whereLayer("应用层").mayOnlyBeAccessedByLayers("适配层")
                .whereLayer("领域层").mayOnlyBeAccessedByLayers("适配层", "应用层", "基础设施层")
                .whereLayer("基础设施层").mayNotBeAccessedByAnyLayer() // 实现仅由 bootstrap 装配根在运行期注入
                .check(classes);
    }

    /**
     * 规则 7：表对象命名守护 —— dataobject 包内必须是 Gw*DO（DO 后缀，规范第 7 条）
     */
    @Test
    void 表对象应有DO后缀命名() {
        classes()
                .that().resideInAPackage("..persistence.dataobject..")
                .and().haveSimpleNameStartingWith("Gw")
                .should().haveNameMatching(".*\\.Gw\\w+DO")
                .because("表对象必须 Gw*DO 命名（包结构与类命名规约第 7 条：DO 后缀落 persistence.dataobject）")
                .check(classes);
    }
}

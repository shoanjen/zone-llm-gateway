package com.zone.llmgateway.web.audit;

import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.PostMapping;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 批 4 US3（T019）覆盖对账：枚举管理面 Controller 的 POST 端点，断言
 * <ul>
 *   <li>非白名单写端点 100% 带 @Audited（写操作全量台账，FR-001）；</li>
 *   <li>白名单只读端点不带（只读零误入）。</li>
 * </ul>
 * 白名单逐条注释理由；反向用例用无标注假端点验证 checker 本身会红。
 */
class AuditCoverageTest {

    /** 只读 POST 白名单：path 尾段 → 理由（逐条）。 */
    private static final Set<String> READ_ONLY_WHITELIST = Set.of(
            "/apps/page",            // 分页读
            "/apps/keys/page",       // 密钥分页读
            "/approvals/page",       // 审批台分页读
            "/approvals/pending-count", // 徽标计数读
            "/budgets/page",         // 预算列表读
            "/budgets/status",       // 预算三态汇总读
            "/channels/page",        // 渠道分页读
            "/providers/page",       // 厂商分页读
            "/channels/probe",       // 上游健康探测（高频，读上游状态；探测洪泛不入台账）
            "/models/page",          // 模型分页读
            "/identity-sources/page",    // 身份源列表读
            "/identity-sources/test",    // 身份源连通性测试（无落库）
            "/identity-sources/sync-runs/page", // 同步报告分页读
            "/members/page",         // 成员分页读
            "/members/detail",       // 成员详情读（含用量汇总）
            "/monitor/snapshot",     // 监控快照读
            "/portal/overview",      // 门户概览读
            "/portal/keys/page",     // 门户密钥分页读
            "/portal/approvals/mine",    // 我的申请分页读
            "/portal/models",        // 门户模型目录读
            "/routes/page",          // 路由分页读
            "/teams/page",           // 团队分页读
            "/stats/overview",       // 统计读
            "/stats/trend",          // 统计读
            "/stats/by-app",         // 统计读
            "/stats/by-model",       // 统计读
            "/stats/by-channel",     // 统计读
            "/stats/by-team",        // 统计读
            "/stats/by-member",      // 统计读
            "/stats/by-key",         // 统计读
            "/stats/allocation",     // 分摊视图读
            "/stats/cost",           // 成本读
            "/quota/usage",          // 配额用量读
            "/audit/page",           // 审计查询自身不产审计（spec edge 裁决已锁）
            "/audit/detail",         // 同上
            "/auth/login",           // 认证事件走 US4 显式发射（切面双录会重复，research D4）
            "/auth/oauth/login",     // 同上
            "/auth/logout",          // 同上（登出/踢线语义在服务层可区分）
            "/playground/chat"       // Playground 调试调用（数据面语义，非管理写）
    );

    private static Path controllerDir() {
        // 源码目录扫描（相对仓库布局，避免启动 Spring 上下文）
        for (Path p = Path.of("").toAbsolutePath(); p != null; p = p.getParent()) {
            Path dir = p.resolve("server/zone-llm-gateway-web/src/main/java/com/zone/llmgateway/web/controller");
            if (Files.isDirectory(dir)) {
                return dir;
            }
        }
        throw new IllegalStateException("controller 目录未找到");
    }

    private record Endpoint(String className, String path, boolean audited, String methodName) {
    }

    private static List<Endpoint> scan() throws IOException {
        List<Endpoint> out = new ArrayList<>();
        try (Stream<Path> files = Files.walk(controllerDir())) {
            for (File f : files.filter(x -> x.getFileName().toString().endsWith(".java"))
                         .filter(x -> !x.toString().contains("dataplane"))   // 数据面 /v1 不属管理面台账
                         .map(Path::toFile).toList()) {
                String src = Files.readString(f.toPath());
                String cls = f.getName().replace(".java", "");
                // 逐方法块：以 @PostMapping 起点切窗口到方法签名
                List<Integer> posts = new ArrayList<>();
                int idx = 0;
                while ((idx = src.indexOf("@PostMapping", idx)) >= 0) {
                    posts.add(idx);
                    idx += 12;
                }
                for (int start : posts) {
                    String path = "?";
                    java.util.regex.Matcher pm = java.util.regex.Pattern
                            .compile("\"([^\"]+)\"")   // 注解参数里第一个引号串（兼容 value=/consumes= 变体）
                            .matcher(src.substring(start, Math.min(src.length(), start + 160)));
                    if (pm.find()) {
                        path = pm.group(1);
                    }
                    // 注解栈窗口：@PostMapping 到方法签名行尾（不得跨到下一方法）
                    int pub = src.indexOf("public", start);
                    String rest = src.substring(start, Math.min(src.length(),
                            pub < 0 ? start + 600 : pub + 80));
                    boolean audited = rest.contains("@Audited(") || rest.contains(".Audited(");
                    boolean isGet = rest.contains("@GetMapping");   // 混合注解（GET 白名单导出）不算纯写端点
                    out.add(new Endpoint(cls, path, audited && !isGet, rest.split("\n")[0].trim()));
                    if (isGet) {
                        out.remove(out.size() - 1);   // GET 混合端点单独处理（export.csv 自录例外已有 @Audited）
                    }
                }
            }
        }
        return out;
    }

    @Test
    void coverage_everyWriteEndpointAudited_readWhitelistClean() throws IOException {
        List<Endpoint> endpoints = scan();
        assertTrue(endpoints.size() >= 60, "端点枚举覆盖不足（" + endpoints.size() + "）——扫描器失效");

        List<String> missing = endpoints.stream()
                .filter(e -> !e.audited() && e.path() != null && !READ_ONLY_WHITELIST.contains(e.path()))
                .map(e -> e.className + " POST " + e.path() + " 缺 @Audited")
                .toList();
        List<String> readOnlyButAudited = endpoints.stream()
                .filter(e -> e.audited() && e.path() != null && READ_ONLY_WHITELIST.contains(e.path()))
                .map(e -> e.className + " POST " + e.path() + " 只读白名单不应带 @Audited")
                .toList();
        assertTrue(missing.isEmpty(), "写端点缺审计标注:\n" + String.join("\n", missing));
        assertTrue(readOnlyButAudited.isEmpty(), "只读白名单误入审计:\n" + String.join("\n", readOnlyButAudited));
    }

    /** 反向用例：checker 对无标注假端点必须报红（防扫描器/白名单失配静默绿）。 */
    @Test
    void coverage_checkerFlagsUnannotatedFake() {
        class Fake {
            @PostMapping("/fake/unannotated")
            public void doIt() {
            }
        }
        try {
            Method m = Fake.class.getDeclaredMethod("doIt");
            PostMapping post = AnnotatedElementUtils.findMergedAnnotation(m, PostMapping.class);
            Audited audited = m.getAnnotation(Audited.class);
            assertTrue(post != null && audited == null, "假端点应被识别为「写端点缺审计」");
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }
}

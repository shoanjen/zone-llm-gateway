# 批 1 · 开源适配 — 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

本项目由项目负责人指定：不使用子任务代理，按 superpowers:executing-plans 在主会话逐任务实施。

**Goal:** 让一个不了解作者工作区的开发者 clone 本仓库后能构建、一条命令起全套、登录控制台、不用任何厂商密钥跑通一次对话，同时作者本机开发方式不变。

**Architecture:** 三段交付——解耦（配置面与启动流程按「不配置即关闭/通用默认」重排）、可用性（首管理员初始化 + 基础种子 + 演示数据 + 控制台随 jar 发布 + Docker 一键起）、发布面（许可证/README/CI/suite 钉版）。启动流程集中在装配根一个 Runner 里，按主密钥 → 首管理员 → 基础种子 → 演示数据的顺序执行。

**Tech Stack:** Java 21、Spring Boot 3.5.6、MyBatis-Plus、fastjson2、JUnit 5、Mockito、ArchUnit；React 18、TypeScript、Vite 5、vitest、testing-library；Docker、GitHub Actions。

**Spec:** `docs/superpowers/specs/2026-12-13-open-source-adoption-design.md`

## Global Constraints

- suite 依赖坐标不变（`com.zone.middleware`），钉正式版 `1.0.1`，仓库 id `zone-middleware-releases`、地址 `https://shoanjen.github.io/zone-middleware-support/maven-repo`（2026-12-14 已随 tag `v1.0.1` 发布上线）。
- 契约不变：数据面 `/v1/**` OpenAI + Bearer 不签名；管理面 `/api/admin/v1/**` 动作式 + 签名链不变。新增端点仅两个：`POST /api/admin/v1/demo/import`（签名+登录）、`GET /api/console/v1/config`（无签名只读）。
- 不新增表、端口、中间件；镜像不烘焙任何密钥；dev/test 下作者本机行为不变（既有文件输出/端口/采集路径全部保持）。
- 编码规范：入参 ≥2 抽对象；公共方法 javadoc；service impl 公共方法套 guard；ArchUnit 七条；JSON 一律 fastjson2；表对象 `Gw*DO`；Req 落 `service.request`、Res 落 `service.response`。
- **所有集成测试与后端全量命令一律带隔离参数**：`-Dgw.it.db-name=zone_llm_gateway_test_b1 -Dgw.it.redis-db=10`（批 0 交付的覆盖机制；缺省值是批 0 用的，不要撞）。
- 全部工作在 worktree `/Users/shoanjen/Projects/zone-llm-gateway/.worktrees/batch1-open-source-adoption`、分支 `batch1-open-source-adoption` 上进行；**不碰主工作区、不推送**。git 命令一律先 `cd` 进 worktree。
- 每个任务末尾的提交步骤，仅在项目负责人同意「按任务提交」后执行。

## 路径与命令约定

- `S:<module>/<path>` = `server/zone-llm-gateway-<module>/src/main/java/com/zone/llmgateway/<path>`；`T:<module>/<path>` 同理指 test 源根。
- 资源文件写全相对路径（如 `server/zone-llm-gateway-bootstrap/src/main/resources/application.yml`）。
- 单模块测试：`cd server && mvn -q -pl zone-llm-gateway-<module> -am test -Dtest='<类>' -Dsurefire.failIfNoSpecifiedTests=false`；bootstrap 的测试命令追加隔离参数。
- 前端单文件测试：`cd web && pnpm vitest run <file>`。
- 涉及真实启动的验证统一用 `--server.port=0` + 从标准输出解析 `Tomcat started on port (\d+)`，绝不占用 8215/5209。

## Review Focus

设计稿没有逐一写到、最可能在实际使用中出问题的五种输入，各自已挂到对应任务的测试：

1. **SPA 回退吞掉未知接口路径**：如 `/foo.txt`、`/api2/x` 这类路径不得返回控制台页面（期望 404 JSON 错误体）——保留前缀与扩展名双条件（任务 9 纯函数测试）。
2. **首管理员密码长度边界**：BCrypt 只取前 72 字节；密码 <8 字节或 >72 字节、用户名 >32 字符必须拒绝启动而非静默截断（任务 2 定界测试）。
3. **分页 total 异常时的取全量助手**：服务端 `total` 不可信（返回 0 但有记录、或值巨大）时，助手以「短页」终止并设硬页数上限，不死循环、不漏取（任务 10 测试）。
4. **演示数据半途失败后重导入**：渠道建了、模型没建成——重导入因 `demo-mock` 已存在整体跳过，不重复造厂商（任务 4 测试）。
5. **管理员已存在时重启**：环境变量里的初始密码不得覆盖已改过的密码；空表但未配密码时提示而非失败启动（任务 2/5 测试）。

---

### Task 1: 仓储支撑：管理员计数/保存、路由按 id 批量查

**Files:**
- Modify: `S:domain/repository/AdminUserRepository.java`
- Modify: `S:domain/repository/RouteRepository.java`
- Modify: `S:infrastructure/persistence/repository/AdminUserRepositoryImpl.java`
- Modify: `S:infrastructure/persistence/repository/RouteRepositoryImpl.java`
- Test: Create `T:infrastructure/persistence/repository/AdminUserRepositoryImplTest.java`
- Test: Modify `T:infrastructure/persistence/repository/RouteRepositoryImplPageTest.java`

**Interfaces:**
- Consumes: 无。
- Produces:
  - `long AdminUserRepository.count()`——管理员总数。
  - `void AdminUserRepository.save(AdminUser admin)`——新增并回写自增 id。
  - `List<Route> RouteRepository.findByIds(List<Long> ids)`——按 id 批量查，`ids` 为空时直接返回空列表、不触库；结果无序约定。

- [ ] **Step 1: Write the failing tests**

`AdminUserRepositoryImplTest`（新建，mock `GwAdminUserMapper`，参照同包 `GovernanceRepositoriesTest` 的 mock 风格）：

```java
class AdminUserRepositoryImplTest {

    private final GwAdminUserMapper mapper = Mockito.mock(GwAdminUserMapper.class);
    private final AdminUserRepositoryImpl repo = new AdminUserRepositoryImpl(mapper);

    @Test
    void count_shouldDelegateToSelectCount() {
        Mockito.when(mapper.selectCount(Mockito.any())).thenReturn(2L);
        assertEquals(2L, repo.count());
    }

    @Test
    void save_shouldInsertRowAndBackfillId() {
        Mockito.when(mapper.insert(Mockito.any(GwAdminUserDO.class))).thenAnswer(inv -> {
            inv.getArgument(0, GwAdminUserDO.class).setId(9L);
            return 1;
        });
        AdminUser admin = new AdminUser();
        admin.setUsername("admin");
        admin.setPasswordHash("bcrypt-hash");
        admin.setStatus(1);
        repo.save(admin);
        ArgumentCaptor<GwAdminUserDO> cap = ArgumentCaptor.forClass(GwAdminUserDO.class);
        Mockito.verify(mapper).insert(cap.capture());
        assertEquals("admin", cap.getValue().getUsername());
        assertEquals("bcrypt-hash", cap.getValue().getPasswordHash());
        assertEquals(9L, admin.getId());
    }
}
```

`RouteRepositoryImplPageTest` 追加（沿用该类既有的 TableInfo 预热写法）：

```java
@Test
void findByIds_shouldReturnMappedRoutes() {
    // 预热后：mapper.selectList 返回两个 DO → 转实体列表；空入参不触库
    Mockito.when(routeMapper.selectList(Mockito.any())).thenReturn(List.of(routeDO(1L, "r-1"), routeDO(2L, "r-2")));
    List<Route> routes = repository.findByIds(List.of(1L, 2L));
    assertEquals(List.of("r-1", "r-2"), routes.stream().map(Route::getAlias).toList());
    assertTrue(repository.findByIds(List.of()).isEmpty());
    Mockito.verify(routeMapper, Mockito.times(1)).selectList(Mockito.any());
}
```

（`routeDO` 为类内既有/新增的私有 DO 工厂，字段按 `GwRouteDO` 实际列构造。）

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd server && mvn -q -pl zone-llm-gateway-infrastructure -am test -Dtest='AdminUserRepositoryImplTest,RouteRepositoryImplPageTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败，`count`/`save`/`findByIds` 不存在。

- [ ] **Step 3: Implement**
- `AdminUserRepository`：两个新方法 + javadoc（`@param`/`@return`）。
- `AdminUserRepositoryImpl`：`count()` = `mapper.selectCount(null)`；`save()` 经 `GwAdminUserTranslator` DO 转换后 `insert` 并回写 id（Translator 缺 `toDO` 则按 `GwAppTranslator` 对称补一个）。
- `RouteRepository`：`findByIds` + javadoc；Impl 用 `LambdaQueryWrapper<GwRouteDO>().in(GwRouteDO::getId, ids)`，空列表短路返回 `List.of()`。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd server && mvn -q -pl zone-llm-gateway-infrastructure -am test -Dtest='AdminUserRepositoryImplTest,RouteRepositoryImplPageTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 两类全部通过。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-domain server/zone-llm-gateway-infrastructure
git commit -m "feat(domain): 管理员仓储补计数与保存，路由仓储补按 id 批量查"
```

---

### Task 2: 首管理员初始化用例

**Files:**
- Create: `S:service/request/AdminInitCmd.java`
- Create: `S:service/service/FirstAdminAppService.java`
- Create: `S:service/service/impl/FirstAdminAppServiceImpl.java`
- Modify: `S:common/config/GatewayProperties.java`（顶层新增 `adminUsername = "admin"`、`adminPassword = ""`）
- Test: Create `T:service/service/FirstAdminAppServiceTest.java`

**Interfaces:**
- Consumes: 任务 1 的 `AdminUserRepository.count()`/`save()`。
- Produces: `boolean FirstAdminAppService.ensureFirstAdmin(AdminInitCmd cmd)`——`true` = 本次创建。管理员表非空、或空但密码未配置 → 跳过（`false`，未配置时打 ZoneLog.warn 指路）。用户名 >32 字符、密码字节数 ∉ [8,72] → 抛 `ZoneBusinessException(BusinessError.PARAM_INVALID)`。`save` 撞唯一键（并发首启）→ 按已创建处理返回 `false`。密文由 impl 内 `new BCryptPasswordEncoder()` 生成（与 `AdminAuthAppServiceImpl` 同款）。
- `AdminInitCmd(String username, String password)` record。

- [ ] **Step 1: Write the failing test**

```java
class FirstAdminAppServiceTest {

    private final AdminUserRepository adminUserRepository = mock(AdminUserRepository.class);
    private final FirstAdminAppService service = new FirstAdminAppServiceImpl(adminUserRepository);

    @Test
    void emptyTableWithPassword_shouldCreateWithBcryptHash() {
        when(adminUserRepository.count()).thenReturn(0L);
        ArgumentCaptor<AdminUser> cap = ArgumentCaptor.forClass(AdminUser.class);
        assertTrue(service.ensureFirstAdmin(new AdminInitCmd("admin", "test-pass-123")));
        verify(adminUserRepository).save(cap.capture());
        assertEquals("admin", cap.getValue().getUsername());
        assertNotEquals("test-pass-123", cap.getValue().getPasswordHash());
        assertTrue(new BCryptPasswordEncoder().matches("test-pass-123", cap.getValue().getPasswordHash()));
    }

    @Test
    void existingAdmin_shouldSkipAndNeverOverwrite() {
        when(adminUserRepository.count()).thenReturn(1L);
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", "test-pass-123")));
        verify(adminUserRepository, never()).save(any());
    }

    @Test
    void emptyTableWithoutPassword_shouldSkipWithHint() {
        when(adminUserRepository.count()).thenReturn(0L);
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", "")));
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", null)));
        verify(adminUserRepository, never()).save(any());
    }

    @Test
    void invalidInputs_shouldThrowParamInvalid() {
        when(adminUserRepository.count()).thenReturn(0L);
        assertThrows(ZoneBusinessException.class, () -> service.ensureFirstAdmin(new AdminInitCmd("a".repeat(33), "test-pass-123")));
        assertThrows(ZoneBusinessException.class, () -> service.ensureFirstAdmin(new AdminInitCmd("admin", "short7")));
        assertThrows(ZoneBusinessException.class, () -> service.ensureFirstAdmin(new AdminInitCmd("admin", "x".repeat(73))));
    }

    @Test
    void duplicateKeyOnConcurrentFirstBoot_shouldTreatAsCreated() {
        when(adminUserRepository.count()).thenReturn(0L);
        doThrow(new DuplicateKeyException("uk_admin_username")).when(adminUserRepository).save(any());
        assertFalse(service.ensureFirstAdmin(new AdminInitCmd("admin", "test-pass-123")));
    }
}
```

（密码按 UTF-8 字节数计界，73 字节的用例用单字节字符。）

- [ ] **Step 2: Run test to verify it fails**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='FirstAdminAppServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败，类与命令对象不存在。

- [ ] **Step 3: Implement**
- `AdminInitCmd`：record + javadoc。
- `FirstAdminAppService` 接口 + javadoc（功能句 + `@param`/`@return`/`@throws`，`@throws` 写 PARAM_INVALID）。
- `FirstAdminAppServiceImpl`：公共方法套 guard；空表且密码空 → `ZoneLog.warn("FirstAdminAppService", "ensureFirstAdmin", "管理员表为空且未配置初始密码（环境变量 LLM_GW_ADMIN_PASSWORD），跳过创建")`。

- [ ] **Step 4: Run test to verify it passes**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='FirstAdminAppServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `Tests run: 5, Failures: 0, Errors: 0`。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-service server/zone-llm-gateway-common
git commit -m "feat(service): 首管理员初始化用例（空表+密码校验+并发幂等）"
```

---

### Task 3: Playground 虚拟应用基础种子

**Files:**
- Create: `S:service/service/PlaygroundSeedAppService.java`
- Create: `S:service/service/impl/PlaygroundSeedAppServiceImpl.java`
- Test: Create `T:service/service/PlaygroundSeedAppServiceTest.java`

**Interfaces:**
- Consumes: `AppRepository.existsByAppCode(String)`/`save(App)`；`AppAdminService.create(AppUpsertReq)`（走既有用例，校验与副作用与手工创建一致）；`GatewayProperties.getPlayground().getAppCode()`。
- Produces: `boolean PlaygroundSeedAppService.ensurePlaygroundApp()`——`true` = 本次补建。已存在返回 `false` 不再触碰。

- [ ] **Step 1: Write the failing test**

```java
class PlaygroundSeedAppServiceTest {

    private final AppAdminService appAdminService = mock(AppAdminService.class);
    private final AppRepository appRepository = mock(AppRepository.class);
    private final PlaygroundSeedAppService service =
            new PlaygroundSeedAppServiceImpl(appAdminService, appRepository, new GatewayProperties());

    @Test
    void missingApp_shouldCreateViaAdminService() {
        when(appRepository.existsByAppCode("playground")).thenReturn(false);
        assertTrue(service.ensurePlaygroundApp());
        ArgumentCaptor<AppUpsertReq> cap = ArgumentCaptor.forClass(AppUpsertReq.class);
        verify(appAdminService).create(cap.capture());
        assertEquals("playground", cap.getValue().getAppCode());
        assertEquals(Integer.valueOf(1), cap.getValue().getStatus());
        assertNull(cap.getValue().getQpmLimit());
        assertNull(cap.getValue().getDailyTokenQuota());
    }

    @Test
    void existingApp_shouldSkip() {
        when(appRepository.existsByAppCode("playground")).thenReturn(true);
        assertFalse(service.ensurePlaygroundApp());
        verify(appAdminService, never()).create(any());
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='PlaygroundSeedAppServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败，类不存在。

- [ ] **Step 3: Implement**
- 接口 javadoc（含「Playground 页面依赖该虚拟应用归属调用，代码假设其存在，本用例保证全新安装后即有」）。
- Impl 走 `AppAdminService.create(AppUpsertReq{appCode=props.appCode, name="Playground 调试台", status=1})`（限额四项全部 null：实体对 null 的语义 = 配额不限额、限流回落全局默认，已在 `App.withinDailyQuota` 与 `DataPlanePipelineServiceImpl.doCheckGovernance` 核实）；guard 按规约。

- [ ] **Step 4: Run test to verify it passes**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='PlaygroundSeedAppServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `Tests run: 2, Failures: 0, Errors: 0`。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-service
git commit -m "feat(service): Playground 虚拟应用基础种子（缺失即补建）"
```

---

### Task 4: 演示数据导入用例与管理面端点

**Files:**
- Create: `S:service/response/DemoSeedRes.java`
- Create: `S:service/service/DemoSeedAppService.java`
- Create: `S:service/service/impl/DemoSeedAppServiceImpl.java`
- Create: `S:web/controller/DemoSeedController.java`
- Test: Create `T:service/service/DemoSeedAppServiceTest.java`

**Interfaces:**
- Consumes: `ProviderRepository.existsByCode("demo-mock")`；`ProviderAdminService.create(ProviderReq)`；`ChannelAdminService.create(ChannelUpsertReq)`/`createModel(ModelUpsertReq)`；`RouteAdminService.create(RouteUpsertReq)`/`saveTargets(RouteTargetsReq)`；`AppAdminService.create(AppUpsertReq)`；Res record 访问器 `id()`。
- Produces:
  - `boolean DemoSeedAppService.importDemo()`——幂等：`demo-mock` 已存在 → `false` 且零调用；全新 → 按厂商→渠道→模型→路由→候选→应用顺序创建，返回 `true`。
  - `DemoSeedRes(boolean created)` record（@Schema）。
  - `POST /api/admin/v1/demo/import`——类级 `@ZoneSignCheck`（requireLogin=true），`ZoneResult.ok(new DemoSeedRes(...))`，`@Tag`/`@Operation` 与方法 javadoc 同文。

- [ ] **Step 1: Write the failing test**

```java
class DemoSeedAppServiceTest {

    private final ProviderRepository providerRepository = mock(ProviderRepository.class);
    private final ProviderAdminService providerAdminService = mock(ProviderAdminService.class);
    private final ChannelAdminService channelAdminService = mock(ChannelAdminService.class);
    private final RouteAdminService routeAdminService = mock(RouteAdminService.class);
    private final AppAdminService appAdminService = mock(AppAdminService.class);
    private final DemoSeedAppService service = new DemoSeedAppServiceImpl(
            providerRepository, providerAdminService, channelAdminService, routeAdminService, appAdminService);

    @BeforeEach
    void stubCreated() {
        when(providerAdminService.create(any())).thenReturn(new ProviderRes(1L, "demo-mock", null, null, null, null, null, null, null));
        when(channelAdminService.create(any())).thenReturn(new ChannelRes(7L, null, null, null, null, null, null, null, null, null, null, null));
        when(channelAdminService.createModel(any())).thenReturn(new ModelRes(8L, null, null, null, null, null, null, null, null));
        when(routeAdminService.create(any())).thenReturn(new RouteRes(9L, null, null, null, null, null, null, null));
        when(appAdminService.create(any())).thenReturn(mock(AppRes.class));
    }

    @Test
    void existingDemoProvider_shouldSkipEntirely() {
        when(providerRepository.existsByCode("demo-mock")).thenReturn(true);
        assertFalse(service.importDemo());
        verifyNoInteractions(providerAdminService, channelAdminService, routeAdminService, appAdminService);
    }

    @Test
    void freshInstall_shouldCreateChainInOrder() {
        when(providerRepository.existsByCode("demo-mock")).thenReturn(false);
        assertTrue(service.importDemo());
        InOrder order = inOrder(providerAdminService, channelAdminService, routeAdminService, appAdminService);
        order.verify(providerAdminService).create(any(ProviderReq.class));
        order.verify(channelAdminService).create(any(ChannelUpsertReq.class));
        order.verify(channelAdminService).createModel(any(ModelUpsertReq.class));
        order.verify(routeAdminService).create(any(RouteUpsertReq.class));
        order.verify(routeAdminService).saveTargets(argThat(req -> req.getTargets().get(0).getChannelId() == 7L
                && req.getTargets().get(0).getModelId() == 8L));
        order.verify(appAdminService).create(any(AppUpsertReq.class));
    }

    @Test
    void freshInstall_shouldCarryExactDemoValues() {
        when(providerRepository.existsByCode("demo-mock")).thenReturn(false);
        service.importDemo();
        ArgumentCaptor<ProviderReq> provider = ArgumentCaptor.forClass(ProviderReq.class);
        verify(providerAdminService).create(provider.capture());
        assertEquals("demo-mock", provider.getValue().getCode());
        assertEquals("mock", provider.getValue().getAdapter());
        ArgumentCaptor<ChannelUpsertReq> channel = ArgumentCaptor.forClass(ChannelUpsertReq.class);
        verify(channelAdminService).create(channel.capture());
        assertEquals("demo-channel", channel.getValue().getCode());
        assertEquals("NONE", channel.getValue().getCredentialMode());
        assertTrue(channel.getValue().getExtra().contains("\"chunkIntervalMs\":120"));
    }
}
```

（`stubCreated` 里各 Res 的构造参数按实际 record 组件数对齐，测试里只填 `id` 组件。）

- [ ] **Step 2: Run test to verify it fails**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='DemoSeedAppServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败，类不存在。

- [ ] **Step 3: Implement**
- 演示数据常量：厂商 `demo-mock`/「演示 Mock 厂商」/adapter `mock`/status 1；渠道 `demo-channel`/「演示渠道」/provider `demo-mock`/timeoutMs 60000/credentialMode `NONE`/extra `{"chunkIntervalMs":120,"totalTokens":60,"failRate":0.0}`；模型 `demo-chat`/capability `chat`/channelId 取 `ChannelRes.id()`/status 1；路由 alias `demo-chat`/「演示路由」/maxFailover 3/status 1；候选 `[{channelId=渠道id, modelId=模型id, priority=100, weight=100, degraded=false}]`；应用 `demo-app`/「演示应用」/status 1。mock 上游不发外部请求、零费用。
- Controller：javadoc + `@Operation(summary = "导入演示数据（幂等：demo- 前缀厂商已存在则跳过）")`；无入参（动作式 POST，无 Req）——出参 `DemoSeedRes`。
- guard 按规约。

- [ ] **Step 4: Run test to verify it passes**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='DemoSeedAppServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `Tests run: 3, Failures: 0, Errors: 0`。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-service server/zone-llm-gateway-web
git commit -m "feat(service): 演示数据导入用例与管理面端点（幂等，全走既有应用服务）"
```

---

### Task 5: 启动流程（装配根）：主密钥守卫 + 三步初始化

**Files:**
- Create: `S:bootstrap/config/GatewayStartupRunner.java`
- Modify: `S:common/config/GatewayProperties.java`（顶层 `demoSeed = false`；新增内部类 `Security{ requireMasterKey = false }`）
- Test: Create `T:bootstrap/config/GatewayStartupRunnerTest.java`
- Test: Create `T:bootstrap/integration/StartupBootstrapIntegrationTest.java`

**Interfaces:**
- Consumes: 任务 2–4 的三个用例；`AesGcm.MASTER_KEY_ENV`（`LLM_GW_MASTER_KEY`，与 `ChannelAdminServiceImpl`/`CredentialResolver` 同源 `System.getenv`）。
- Produces: 启动顺序固定为——主密钥检查 → `ensureFirstAdmin` → `ensurePlaygroundApp` →（`demoSeed` 时）`importDemo`。主密钥开关打开而值为空 → 抛 `IllegalStateException`（启动失败，消息含环境变量名）。
- 环境变量优先于 yml：`LLM_GW_ADMIN_USERNAME`/`LLM_GW_ADMIN_PASSWORD`/`LLM_GW_DEMO_SEED` 经 `System.getenv` 读取，为空回退 `GatewayProperties.adminUsername/adminPassword/demoSeed`（机制同 `LLM_GW_MASTER_KEY` 先例，设计稿 §5.6/5.7 已按此修订）。

- [ ] **Step 1: Write the failing tests**

`GatewayStartupRunnerTest`（纯 Mockito，不启 Spring；`env(String)` 为 protected 可覆写钩子）：

```java
class GatewayStartupRunnerTest {

    private final FirstAdminAppService firstAdmin = mock(FirstAdminAppService.class);
    private final PlaygroundSeedAppService playgroundSeed = mock(PlaygroundSeedAppService.class);
    private final DemoSeedAppService demoSeed = mock(DemoSeedAppService.class);
    private final GatewayProperties props = new GatewayProperties();
    private GatewayStartupRunner runner;

    @BeforeEach
    void setUp() {
        runner = new GatewayStartupRunner(props, firstAdmin, playgroundSeed, demoSeed) {
            @Override
            protected String env(String name) { return switch (name) {
                case "LLM_GW_ADMIN_USERNAME" -> "boot-admin";
                case "LLM_GW_ADMIN_PASSWORD" -> "boot-pass-123";
                case "LLM_GW_DEMO_SEED" -> demoSeedEnv;
                default -> null; }; };
        };
    }

    @Test
    void run_shouldExecuteInFixedOrder() {
        props.getSecurity().setRequireMasterKey(false);
        InOrder order = inOrder(firstAdmin, playgroundSeed, demoSeed);
        runner.run(null);
        order.verify(firstAdmin).ensureFirstAdmin(new AdminInitCmd("boot-admin", "boot-pass-123"));
        order.verify(playgroundSeed).ensurePlaygroundApp();
        order.verify(demoSeed, never()).importDemo();
    }

    @Test
    void demoSeedEnabled_shouldImportLast() {
        props.getSecurity().setRequireMasterKey(false);
        runner.demoSeedEnv = "true";
        runner.run(null);
        InOrder order = inOrder(playgroundSeed, demoSeed);
        order.verify(playgroundSeed).ensurePlaygroundApp();
        order.verify(demoSeed).importDemo();
    }

    @Test
    void requiredMasterKeyMissing_shouldFailStartupNamingTheEnv() {
        props.getSecurity().setRequireMasterKey(true);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> runner.run(null));
        assertTrue(e.getMessage().contains("LLM_GW_MASTER_KEY"));
        verifyNoInteractions(firstAdmin, playgroundSeed, demoSeed);
    }
}
```

（`demoSeedEnv` 为测试可设的包内字段；实现类的 `env` 钩子默认 `System.getenv(name)`。）

`StartupBootstrapIntegrationTest`（`@SpringBootTest` RANDOM_PORT，属性覆写建库种子，`@BeforeAll`/`@AfterAll` 的建删库照抄 `DataPlaneIntegrationTest` 的 JDBC 助手，库名同样读 `-Dgw.it.db-name`）：

```java
@SpringBootTest(classes = GatewayApplication.class, webEnvironment = RANDOM_PORT, properties = {
        "spring.datasource.url=...b1 库...",
        "spring.datasource.username=root", "spring.datasource.password=rootroot",
        "spring.data.redis.database=${gw.it.redis-db:5}", "spring.flyway.enabled=false",
        "spring.threads.virtual.enabled=false",
        "llm-gateway.admin-username=bootadmin", "llm-gateway.admin-password=boot-pass-123",
        "llm-gateway.demo-seed=true"})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class StartupBootstrapIntegrationTest {

    @Test
    @Order(1)
    void freshDatabase_shouldBootstrapAdminPlaygroundAndDemo() throws Exception {
        try (Connection conn = DriverManager.getConnection(TEST_DB_URL, "root", "rootroot");
             Statement st = conn.createStatement()) {
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_admin_user WHERE username='bootadmin'"));
            ResultSet rs = st.executeQuery(
                    "SELECT password_hash FROM gw_admin_user WHERE username='bootadmin'");
            assertTrue(rs.next());
            assertNotEquals("boot-pass-123", rs.getString(1));
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_app WHERE app_code='playground'"));
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_provider WHERE code='demo-mock'"));
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_channel WHERE code='demo-channel'"));
            assertEquals(1, count(st, "SELECT COUNT(*) FROM gw_route WHERE alias='demo-chat'"));
        }
    }
}
```

（`count` 为类内小助手；schema 建库逻辑复用 `DataPlaneIntegrationTest` 的私有方法抄写——两测试类各自持 JDBC 助手是既有模式，不抽公共类。）

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd server && mvn -q -pl zone-llm-gateway-bootstrap -am test -Dtest='GatewayStartupRunnerTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败，Runner 不存在。

- [ ] **Step 3: Implement**
- `GatewayStartupRunner implements ApplicationRunner`：`@Component`；`run` 顺序执行；`protected String env(String name) { return System.getenv(name); }`；主密钥检查 `props.getSecurity().isRequireMasterKey() && env(AesGcm.MASTER_KEY_ENV) 为空 → throw new IllegalStateException("主密钥未配置：请设置环境变量 LLM_GW_MASTER_KEY（加密渠道凭据用，首次设置后不可更换）")`。
- 每步结果用 `ZoneLog.info` 留痕（`bootstrap` 模块可用 suite 日志门面）。
- `GatewayProperties`：`Security` 内部类 + `demoSeed` 顶层字段 + javadoc。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd server && mvn -q -pl zone-llm-gateway-bootstrap -am test -Dtest='GatewayStartupRunnerTest' -Dsurefire.failIfNoSpecifiedTests=false`
Run: `cd server && mvn -q -pl zone-llm-gateway-bootstrap -am test -Dtest='StartupBootstrapIntegrationTest' -Dgw.it.db-name=zone_llm_gateway_test_b1 -Dgw.it.redis-db=10 -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 单测 3 条通过；集成 1 条通过（首次真实全链：建库→Flyway 关闭→JDBC 建表→启动 Runner 建管理员/种子/演示）。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-bootstrap server/zone-llm-gateway-common
git commit -m "feat(bootstrap): 启动流程——主密钥守卫、首管理员、基础种子、演示数据按序初始化"
```

---

### Task 6: 配置面解耦：Nacos 按环境、平台开关、prod 守卫与 DB_URL

**Files:**
- Modify: `server/zone-llm-gateway-bootstrap/src/main/resources/application.yml`（移除 `spring.nacos.config.server-addr`；`platform` 段保留地址键）
- Modify: `application-dev.yml` / `application-test.yml`（补回 `spring.nacos.config.server-addr: 127.0.0.1:8848`；新增 `llm-gateway.platform.enabled: true`）
- Modify: `application-prod.yml`（`llm-gateway.security.require-master-key: true`；datasource url 改 `${DB_URL:既有默认串}` 整串可覆盖）
- Modify: `S:infrastructure/config/NacosCorsPolicyHolder.java`（`@Value` 的 server-addr 默认值由 `127.0.0.1:8848` 改为空——空时既有分支打提示后返回，不再重连）
- Modify: `S:infrastructure/job/AggregationService.java`（开关守卫）
- Modify: `S:common/config/GatewayProperties.java`（`Platform` 内部类加 `enabled = false`）
- Test: Create `T:infrastructure/job/AggregationServiceTest.java`
- Test: Modify `T:infrastructure/config/NacosCorsPolicyHolderTest.java`（如有断言旧默认地址的用例则同步）

**Interfaces:**
- Produces: `llm-gateway.platform.enabled`（默认 false；关 = 夜间重算整体不执行不报错）；prod 的主密钥强制经任务 5 的 Runner 生效；dev/test 与作者本机行为不变。

- [ ] **Step 1: Write the failing test**

```java
class AggregationServiceTest {

    private final PlatformAccessQuery platformAccessQuery = mock(PlatformAccessQuery.class);
    private final GwUsageStatDayMapper statMapper = mock(GwUsageStatDayMapper.class);

    @Test
    void disabled_shouldNotTouchPlatform() {
        AggregationService service = new AggregationService(platformAccessQuery, statMapper, new GatewayProperties());
        service.recomputeYesterdayAndCleanup();
        verifyNoInteractions(platformAccessQuery, statMapper);
    }

    @Test
    void enabled_shouldQueryAndRewrite() {
        GatewayProperties props = new GatewayProperties();
        props.getPlatform().setEnabled(true);
        when(platformAccessQuery.dailyAggregation(any())).thenReturn(List.of());
        AggregationService service = new AggregationService(platformAccessQuery, statMapper, props);
        service.recomputeYesterdayAndCleanup();
        verify(platformAccessQuery).dailyAggregation(any());
    }
}
```

（构造器参数顺序按 `AggregationService` 现状：注入 `PlatformAccessQuery`、`GwUsageStatDayMapper`，本任务追加 `GatewayProperties`。）

- [ ] **Step 2: Run test to verify it fails**

Run: `cd server && mvn -q -pl zone-llm-gateway-infrastructure -am test -Dtest='AggregationServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败（构造器与开关不存在）。

- [ ] **Step 3: Implement**
- `AggregationService`：`recomputeYesterdayAndCleanup` 首行 `if (!props.getPlatform().isEnabled()) { ZoneLog.info(...夜间重算未启用...); return; }`。
- `NacosCorsPolicyHolder` 默认值改空；yml 按上表迁移。
- **边界调查步**：查 `spring-alibaba-nacos-config` jar 的 `AutoConfiguration.imports`——若存在「无 `spring.nacos.config.*` 也装配客户端」的 Bean，在 `application-prod.yml` 以 `spring.autoconfigure.exclude` 显式排除并在台账登记类名；确认无则不动。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd server && mvn -q -pl zone-llm-gateway-infrastructure -am test -Dtest='AggregationServiceTest,NacosCorsPolicyHolderTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 全部通过。

- [ ] **Step 5: Commit**

```bash
git add server
git commit -m "feat(infra): 平台查询按开关启用，Nacos 地址按环境收敛，prod 强制主密钥并支持 DB_URL"
```

---

### Task 7: 访问行出口与诊断日志双版配置

**Files:**
- Modify: `server/zone-llm-gateway-bootstrap/src/main/resources/logback-spring.xml`（默认版：`ZLOG_STRUCTURED` → CONSOLE；root 仅 CONSOLE——访问行与诊断日志走标准输出）
- Create: `server/zone-llm-gateway-bootstrap/src/main/resources/logback-access-file.xml`（完整版：console + 常规文件 + `ZLOG_STRUCTURED` → `RollingFileAppender`；文件名与滚动模式经 `<springProperty source="llm-gateway.access-log.file" defaultValue="logs/zone-llm-gateway.jsonl"/>` / `...rolling-pattern...` 注入）
- Modify: `application.yml`（移除 `logging.file.name`——默认版无文件 appender）
- Modify: `application-dev.yml` / `application-test.yml`（`logging.config: classpath:logback-access-file.xml` + `llm-gateway.access-log.file: logs/zone-llm-gateway.jsonl` + `llm-gateway.access-log.rolling-pattern: logs/zone-llm-gateway.%d{yyyy-MM-dd}.jsonl`）

**Interfaces:**
- Produces: dev/test 文件出口与现状逐字节等价（文件名、滚动、保留 3 天、`%m%n` 纯行、AsyncAppender neverBlock 不变）；prod/裸 jar 默认全走标准输出；两种出口不叠加。配置类任务（设计已获 owner 批准），无单测，以运行时冒烟代验。

- [ ] **Step 1: Config changes**
- 按上表落两个 logback 文件与三个 yml（文件版必须包含默认版的全部 appender 语义：`CONFIG_LOG_FILE` 等 Spring Boot defaults 由 include 引入，`LOG_FILE` 属性改由 `logging.file.name` 仍可驱动——dev/test 保留 `logging.file.name: logs/zone-llm-gateway.log`）。
- dev/test 的 `logging.file.name` 移入对应 profile yml（base 移除后 dev/test 需要显式补上，保持作者本机 `.log` 文件路径不变）。

- [ ] **Step 2: Runtime smoke**

Run: `cd server && mvn -q -pl zone-llm-gateway-bootstrap -am test -Dtest='StartupBootstrapIntegrationTest' -Dgw.it.db-name=zone_llm_gateway_test_b1 -Dgw.it.redis-db=10 -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 通过；且 worktree 根出现 `logs/zone-llm-gateway.jsonl`（dev profile 生效文件版）、控制台输出完整保留（两类出口同时可见 = 文件版未丢 CONSOLE）。`ls -la logs/zone-llm-gateway.jsonl` 确认后删除该冒烟产物。

- [ ] **Step 3: Commit**

```bash
git add server
git commit -m "feat(bootstrap): 访问行出口默认标准输出，dev/test 切换文件版（采集路径不变）"
```

---

### Task 8: 控制台运行时配置端点

**Files:**
- Create: `S:service/response/ConsoleConfigRes.java`（record：`signSecret`、`logPlatformUrl`，@Schema 组件级）
- Create: `S:service/service/ConsoleConfigAppService.java`
- Create: `S:service/service/impl/ConsoleConfigAppServiceImpl.java`
- Create: `S:web/controller/console/ConsoleConfigController.java`
- Modify: `S:common/config/GatewayProperties.java`（内部类 `Console{ logPlatformUrl = "" }` → 键 `llm-gateway.console.log-platform-url`；`DataPlane` 内部类加 `publicBaseUrl = "http://localhost:8215/v1"` → 键 `llm-gateway.data-plane.public-base-url`）
- Modify: `S:service/service/impl/CodeGenServiceImpl.java`（`String base = "http://localhost:8215/v1"` 改读 `props.getDataPlane().getPublicBaseUrl()`）
- Test: Create `T:service/service/ConsoleConfigAppServiceTest.java`
- Test: Modify `T:service/service/CodeGenServiceImplTest.java`（无则新建——自定义 `public-base-url` 后 curl 片段含该前缀）

**Interfaces:**
- Consumes: `@Value("${zone.middleware.security.sign.secret:}")`（suite 的签名密钥键）；`GatewayProperties.getConsole().getLogPlatformUrl()`。
- Produces: `ConsoleConfigRes ConsoleConfigAppService.currentConfig()`——`signSecret` 空值归一为空串（nullToBlank）；`GET /api/console/v1/config` **不带** `@ZoneSignCheck`（签名密钥本身要下发浏览器，安全边界不变——密钥本随前端包公开，防篡改/防重放语义靠签名链，设计 §5.4）。
- Test: 构造注入两值 → 断言 Res 两字段与空串归一。

- [ ] **Step 1: Write the failing tests** （构造注入 `"secret-x"`/`"http://g:4702"` → 两字段相等；null 密钥 → `""`；CodeGen 用例：`props.getDataPlane().setPublicBaseUrl("https://gw.example.com/v1")` 后 `samples` 的 curl 片段含该前缀，缺省值时含 `http://localhost:8215/v1`。）

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='ConsoleConfigAppServiceTest,CodeGenServiceImplTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败。

- [ ] **Step 3: Implement**
- 接口/impl javadoc + guard；Controller `@Tag(name = "控制台配置")` + `@Operation(summary = "控制台运行时配置（签名密钥与日志平台地址，只读无鉴权）")` + `ZoneResult.ok(...)`。`web/controller/console/` 新子包落位（对齐 `controller/dataplane` 先例），补该子包 package-info。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='ConsoleConfigAppServiceTest,CodeGenServiceImplTest' -Dsurefire.failIfNoSpecifiedTests=false`
Run: `cd server && mvn -q -pl zone-llm-gateway-web -am test`
Expected: 全部通过（web 编译过 = controller 落位无误）。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-service server/zone-llm-gateway-web server/zone-llm-gateway-common
git commit -m "feat(web): 控制台运行时配置只读端点（签名密钥与日志平台地址下发）"
```

---

### Task 9: SPA 托管与 console 打包 profile

**Files:**
- Create: `S:web/config/SpaForwardResolver.java`（纯函数 + `PathResourceResolver` 子类）
- Create: `S:web/config/SpaWebConfig.java`（`@ConditionalOnResource(resources = "classpath:/static/index.html")` + `WebMvcConfigurer`）
- Modify: `server/zone-llm-gateway-bootstrap/pom.xml`（profile `console`：enforcer `requireFilesExist` 校验 `../web/dist/index.html`，resources 插件把 `web/dist` 复制进 `${project.build.outputDirectory}/static`）
- Test: Create `T:web/config/SpaForwardResolverTest.java`

**Interfaces:**
- Produces: `static boolean SpaForwardResolver.isForwardCandidate(String requestPath)`——保留前缀 `api`、`v1`、`actuator`、`doc.html`、`swagger-ui`、`v3`、`webjars` 的首段不回退；最后一段含扩展名不回退；其余缺文件路径回退 `index.html`。仅当 jar 内有 `static/index.html` 时注册资源链（dev 下 Bean 不生效，行为零变化；未匹配路径仍走既有 404 JSON 建议）。

- [ ] **Step 1: Write the failing test**

```java
class SpaForwardResolverTest {

    @Test
    void spaRoutesWithoutExtension_shouldForward() {
        assertTrue(SpaForwardResolver.isForwardCandidate("/apps"));
        assertTrue(SpaForwardResolver.isForwardCandidate("/a/b/c"));
        assertTrue(SpaForwardResolver.isForwardCandidate("/stats/playground"));
    }

    @Test
    void reservedPrefixesAndExtensions_shouldNotForward() {
        assertFalse(SpaForwardResolver.isForwardCandidate("/api/admin/v1/apps"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/v1/chat/completions"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/actuator/health"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/doc.html"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/swagger-ui/index.html"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/v3/api-docs"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/webjars/x.js"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/assets/app-1.js"));
        assertFalse(SpaForwardResolver.isForwardCandidate("/unknown.json"));
        assertFalse(SpaForwardResolver.isForwardCandidate(""));
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd server && mvn -q -pl zone-llm-gateway-web -am test -Dtest='SpaForwardResolverTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 编译失败，类不存在。

- [ ] **Step 3: Implement**
- `SpaForwardResolver`：首段保留前缀表 + 末段 `contains('.')` 判扩展；`PathResourceResolver` 子类在 `getResource` 里——文件存在返回文件；不存在且 `isForwardCandidate` 返回 `classpath:/static/index.html`；否则 null。
- `SpaWebConfig`：`registry.addResourceHandler("/**").addResourceLocations("classpath:/static/")` + resolver 链；`/assets/**` 映射加一年缓存、`/index.html` 与根 no-store。
- bootstrap pom profile `console`（enforcer 报错文案提示「先执行 cd web && pnpm build」）。

- [ ] **Step 4: Run tests and the packaged-jar runtime check**

Run: `cd server && mvn -q -pl zone-llm-gateway-web -am test -Dtest='SpaForwardResolverTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `Tests run: 2, Failures: 0, Errors: 0`。

Run: `cd web && pnpm build && cd ../server && mvn -q -pl zone-llm-gateway-bootstrap -am package -Pconsole -DskipTests`
Expected: `BUILD SUCCESS`；`unzip -l zone-llm-gateway-bootstrap/target/zone-llm-gateway-bootstrap-1.0.0.jar | grep static/index.html` 有输出。

Run（临时端口脚本）: `JAR=...` 后台 `java -jar "$JAR" --server.port=0`，从标准输出解析 `Tomcat started on port (\d+)`，然后 curl 四断言：
- `GET /` → 200 且 `<title>` 含「控制台」；
- `GET /apps` → 200 且同一 `<title>`（深层路由回退）；
- `GET /v1/models`（无鉴权）→ 401 **JSON**（非 HTML）；
- `GET /unknown.txt` → 404 JSON 错误体（非 HTML）。
结束杀进程。dev profile 连本机 MySQL/Redis 为只读使用（Flyway no-op、Runner 全部跳过——已核实 dev 库已有 playground 应用）。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-web server/zone-llm-gateway-bootstrap web/dist
git commit -m "feat(web): 控制台随 jar 托管——SPA 路由回退与 console 打包 profile"
```

（若 `.gitignore` 排除 `web/dist`，提交不含 dist——按 git 实际行为收尾，不强制 `git add web/dist`。）

---

### Task 10: 前端：运行时配置、平台卡片、取全量助手、端口变量化

**Files:**
- Modify: `web/src/api/sign.ts`（`SIGN_SECRET` 常量 → `let` + `export function setSignSecret(secret: string)`）
- Create: `web/src/api/runtimeConfig.ts`（`fetchConsoleConfig()` + `applyConsoleConfig(cfg)` + `getLogPlatformUrl()`）
- Modify: `web/src/main.tsx`（渲染前 `await fetchConsoleConfig()`，800ms 超时，失败静默回退）
- Modify: `web/src/pages/Dashboard.tsx`（「失败请求检索」卡片按 `logPlatformUrl` 条件渲染，href 取运行时值）
- Create: `web/src/api/fetchAllPages.ts`（`fetchAllPages<T>(path: string, baseBody?: Record<string, unknown>): Promise<T[]>`）
- Modify: `web/src/components/routes/useRoutesData.ts`、`web/src/pages/Apps.tsx`、`web/src/pages/Channels.tsx`（三处 `size: 500` 与 `PAGE_ALL` 全部换 `fetchAllPages`）
- Modify: `web/vite.config.ts` + `web/package.json`（dev/preview 端口与代理目标经 `VITE_PORT`/`VITE_PROXY_TARGET` 环境变量，默认 5209 / `http://localhost:8215` 不变）
- Test: Create `web/src/api/runtimeConfig.test.ts`、`web/src/api/fetchAllPages.test.ts`
- Test: Modify `web/src/pages/Dashboard.test.tsx`

**Interfaces:**
- Consumes: `GET /api/console/v1/config`（任务 8；裸 fetch，不走签名 client）。
- Produces:
  - `setSignSecret(secret)`——注入后 `buildSign` 用新值；缺省链 = 构建期 `VITE_ZONE_SIGN_SECRET` → `'zone-gw-sign-2026-dev'`（现状不变）。
  - `fetchConsoleConfig(): Promise<void>`——成功后 `setSignSecret` + 存 `logPlatformUrl`；任何失败（超时/非 200/解析错）不改现状。
  - `fetchAllPages`——`page` 从 1 递增、`size: 200`（全部仓储钳制值的交集），**以短页终止**（`records.length < 200`），不依赖 `total`；硬上限 100 页防死循环。

- [ ] **Step 1: Write the failing tests**

`fetchAllPages.test.ts`（vi.mock `../api/client`）：

```ts
it('concatenates pages until a short page terminates, ignoring bogus totals', async () => {
  let call = 0;
  (api as Mock).mockImplementation((_m: string, _p: string, body?: { page?: number }) => {
    call += 1;
    const page = body?.page ?? 1;
    return Promise.resolve(page === 3
      ? { total: 0, records: [{ id: 35 }] }          // total=0 但仍有记录：以短页终止
      : { total: 999999, records: Array.from({ length: 200 }, (_, i) => ({ id: i })) });
  });
  const out = await fetchAllPages('/routes/page');
  expect(out).toHaveLength(200 + 200 + 1);
  expect(call).toBe(3);
});

it('caps iterations when the server never returns a short page', async () => {
  (api as Mock).mockImplementation(() =>
    Promise.resolve({ total: 1e9, records: Array.from({ length: 200 }) }));
  const out = await fetchAllPages('/channels/page');
  expect(out).toHaveLength(200 * 100);
});
```

`runtimeConfig.test.ts`：默认 secret 回退构建期变量 → `setSignSecret('s1')` 后 `buildSign` 变化；mock fetch 返回 `{data: {signSecret: 's2', logPlatformUrl: 'u1'}}` → `await fetchConsoleConfig()` 后 `getLogPlatformUrl() === 'u1'`；fetch reject → 不抛异常且值不变。

`Dashboard.test.tsx` 追加：默认（未 apply）→「在 Grafana 中查看失败请求」不在文档中；`applyConsoleConfig({ signSecret: 's', logPlatformUrl: 'http://g:4702' })` 后渲染 → 卡片在且链接含 `http://g:4702/d/zlog-search`。

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd web && pnpm vitest run src/api/fetchAllPages.test.ts src/api/runtimeConfig.test.ts`
Expected: 模块不存在，失败。

- [ ] **Step 3: Implement**
- 按上表改六个文件；`main.tsx` 的 fetch 包 `Promise.race([fetch, 800ms timeout])`，`catch` 后照常渲染（开发模式 Vite 代理未起后端也不卡白屏）。
- vite/package.json 端口变量化：`"dev": "vite --strictPort"`、`"preview": "vite preview --strictPort"`，端口全部收敛进 `vite.config.ts` 读 env（默认值不变）。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd web && pnpm test && pnpm build`
Expected: 前端全量绿（含既有 97 条）+ tsc/build 零错。

- [ ] **Step 5: Commit**

```bash
git add web/src web/vite.config.ts web/package.json
git commit -m "feat(web): 运行时配置拉取、平台卡片可配、列表取全量助手与端口变量化"
```

---

### Task 11: 应用页路由名上限修复

**Files:**
- Modify: `S:service/service/impl/AppAdminServiceImpl.java:60`、`:164`（两处 `routeRepository.page(new PageQuery(1, 500, null))` 名单装配）
- Test: Modify `T:service/service/AppAdminServiceTest.java`

**Interfaces:**
- Consumes: 任务 1 的 `RouteRepository.findByIds(List<Long>)`。
- Produces: 分页/密钥列表的默认路由与绑定路由名称**按本页实际引用的 id 批量解析**，超过 500 条后仍显示完整；`routeRepository.page(1,500,...)` 在这两个方法中清零。

- [ ] **Step 1: Write the failing tests**

在 `AppAdminServiceTest` 既有分页用例上改造：stub 从 `routeRepository.page(...)` 换成 `routeRepository.findByIds(any())`；新增两条——

```java
@Test
void page_shouldResolveRouteNamesBeyondAnyFixedCap() {
    // 两应用默认路由 id = 600 / 601（模拟超 500 条后的路由）
    when(routeRepository.findByIds(argThat(ids -> ids.containsAll(List.of(600L, 601L)))))
            .thenReturn(List.of(routeOf(600L, "cap-600"), routeOf(601L, "cap-601")));
    when(appRepository.page(any())).thenReturn(new PageResult<>(List.of(appWithDefaultRoute(600L), appWithDefaultRoute(601L)), 2));
    PageRes<AppRes> res = service.page(new AppPageReq());
    assertEquals("cap-600", res.records().get(0).defaultRouteName());   // Res 字段名按 AppRes 实际组件
    assertEquals("cap-601", res.records().get(1).defaultRouteName());
    verify(routeRepository, never()).page(any());
}
```

（`routeOf`/`appWithDefaultRoute` 为类内私有工厂；`AppRes` 取名组件按实际定义对齐。）

- [ ] **Step 2: Run tests to verify they fail**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='AppAdminServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 新用例失败（page 路径仍被调用/名字解析不到）。

- [ ] **Step 3: Implement**
- `doPage`：`List<Long> ids = records.stream().map(App::getDefaultRouteId).filter(Objects::nonNull).distinct().toList(); Map<Long, Route> routeById = routeRepository.findByIds(ids).stream().collect(toMap(Route::getId, r -> r));`；`doKeys` 同构（来源换成 `ApiKey::getRouteId`）。

- [ ] **Step 4: Run tests to verify they pass**

Run: `cd server && mvn -q -pl zone-llm-gateway-service -am test -Dtest='AppAdminServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: 全部通过。

- [ ] **Step 5: Commit**

```bash
git add server/zone-llm-gateway-service
git commit -m "fix(service): 应用页路由名按本页引用 id 批量解析，消除 500 条上限"
```

---

### Task 12: 启动脚本与端到端脚本通用化

**Files:**
- Modify: `scripts/start.sh`
- Modify: `scripts/e2e.sh`

**Interfaces:**
- Produces:
  - `start.sh`：凭据文件按 `ENV_FILE` → `<项目根>/.env` → `<上级目录>/.env` 顺序取第一个存在者（作者本机走第三级，行为不变）；`SPRING_PROFILES_ACTIVE`（默认 dev）、`JAVA_OPTS`、`SERVER_PORT` 透传；找到凭据文件才传 `--llm-gateway.env-file`；Nacos 探测仅在 dev profile 下做；`CONSOLE` 提示段注明 `-Pconsole` 打包方式。启动 cwd 保持项目根（dev 日志落点不变）。
  - `e2e.sh`：`PASS` 改为必填环境变量 `ADMIN_PASSWORD`（缺失即提示退出，退出码 1，放在任何请求之前）；平台 ClickHouse 步骤在未提供 `CLICKHOUSE_PASSWORD` 时打印「跳过」而非失败。

- [ ] **Step 1: Implement**（脚本改动 + 顶部注释同步）

- [ ] **Step 2: Verify**

Run: `bash -n scripts/start.sh && bash -n scripts/e2e.sh && (unset ADMIN_PASSWORD; bash scripts/e2e.sh; test $? -eq 1) && echo SYNTAX-AND-GATE-OK`
Expected: `SYNTAX-AND-GATE-OK`（语法合法；无 `ADMIN_PASSWORD` 时脚本在发任何请求前退出）。全量 e2e 留给任务 17。

- [ ] **Step 3: Commit**

```bash
git add scripts
git commit -m "chore(scripts): 启动脚本通用化（env 解析序/profile/JAVA_OPTS），e2e 密码改环境变量"
```

---

### Task 13: 容器与一键启动

**Files:**
- Create: `Dockerfile`（三段：`node:22-alpine` 构建前端 → `maven:3.9-eclipse-temurin-21` 以 `-Pconsole` 打包 → `eclipse-temurin:21-jre-jammy` 运行层；非 root 用户；`HEALTHCHECK` 打 `/actuator/health`；入口 `exec java $JAVA_OPTS -jar app.jar`）
- Create: `docker-compose.yml`（mysql:8.4 + redis:7 + gateway；MySQL/Redis **不映射宿主端口**（网关经服务网络连接，避免撞本机 3306/6379）；网关映射 `${GATEWAY_PORT:-8215}:8215`；数据落卷；`depends_on` 等健康检查）
- Create: `.env.example`（`MYSQL_ROOT_PASSWORD`、`MYSQL_DATABASE`、`GATEWAY_PORT`、`LLM_GW_ADMIN_USERNAME/PASSWORD`、`LLM_GW_MASTER_KEY`（注明生成方法与不可更换）、`ZONE_SIGN_SECRET`、`LLM_GW_DEMO_SEED`、`CLICKHOUSE_PASSWORD`（可选））

**Interfaces:**
- Produces: `docker compose up -d` 一条命令拉起全套；compose 内网关走 `DB_URL`（容器网络 `useSSL=false`），prod profile；主密钥/签名密钥缺失时按任务 5/既有 fail-closed 语义启动失败——`.env.example` 逐键写明。
- gateway 服务 `SPRING_PROFILES_ACTIVE: prod`，环境变量按 `.env` 注入；镜像内无任何密钥。

- [ ] **Step 1: Implement**（三个文件；compose 里 gateway 的 `DB_URL` 默认值 `jdbc:mysql://mysql:3306/${MYSQL_DATABASE:-zone_llm_gateway}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true`）

- [ ] **Step 2: Verify**

Run: `cp .env.example /tmp/gw-b1-compose-test.env && GATEWAY_PORT=8216 docker compose --env-file /tmp/gw-b1-compose-test.env config >/dev/null && echo COMPOSE-CONFIG-OK`
Expected: `COMPOSE-CONFIG-OK`（插值与结构合法）。真实 `up` 冒烟在任务 17（需真实密钥值，不写入任何文件）。

- [ ] **Step 3: Commit**

```bash
git add Dockerfile docker-compose.yml .env.example
git commit -m "feat(docker): 单镜像网关（含控制台）+ compose 一键起全套"
```

---

### Task 14: 发布面文件与仓库卫生

**Files:**
- Create: `LICENSE`（Apache-2.0，版权行 `Copyright 2026 shoanjen`——与 suite 仓同文）
- Create: `README.md`（中文：简介/功能/架构/快速开始两条路径（jar 与 compose）/首次登录与演示数据/配置项表/接口概览/已知边界/开发入口/许可证）
- Create: `README.en.md`（英文对应版，注明详细文档为中文）
- Create: `CONTRIBUTING.md`（构建与测试命令、分支与提交约定、编码规范要点、本地联调未发布 suite 的 `mvn -Dzone-middleware.version=...` 覆盖法、镜像 `mirrorOf` 排除提醒）
- Create: `SECURITY.md`（支持版本、报告方式、已知安全边界：签名密钥随前端下发/首管理员来自环境变量/单管理员账号）
- Create: `CHANGELOG.md`（Keep a Changelog，首条 Unreleased）
- Create: `docs/部署指南.md`（jar、Docker、compose、反向代理、可选 Nacos、访问行字段对接）
- Modify: `.gitignore`（追加 `.worktrees/`、`.claude/`、`.qoder/`、`.specify/`）
- 卫生动作: `git rm -r --cached .claude .qoder .specify`（**只删索引，保留本地文件**）
- Modify: `AGENTS.md`（开头追加「外部读者指引」段：本文件为作者工作区开发存根与批次台账，总纲/根 .env/端口登记仅对作者工作区有意义，外部请看 README 与 CONTRIBUTING；其余不动）
- Modify: `T:common/util/SensitiveMaskerTest.java`（`shoanjen@example.com` → `user@example.com`）
- Modify: `web/.env.example`（注释去掉工作区指向，改通用说明）
- Modify: 对外文案改写——日志、异常消息、`@Schema`/`@Operation` 描述里的「工作区根 .env」改为「凭据文件」（触碰面：`RootEnvWriter`、`CredentialResolver`、`ProviderAdminServiceImpl`、`ProviderReq`、`ChannelAdminService`、`AppAdminService`、`AppController`/`ProviderController`/`ChannelController` 注释与注解、`GatewayProperties.envFile` javadoc；**行为零变化**，只改用户可见字符串；源码内历史批次注释不动）

- [ ] **Step 1: Write the files**（README 配置项表以本计划 Global Constraints 与设计 §5 的键面为准逐键列出）
- [ ] **Step 2: Verify**

Run: `git rm -r --cached .claude .qoder .specify >/dev/null && git status --short | head -8 && ls .claude .qoder .specify >/dev/null && echo LOCAL-KEPT`
Run: `grep -rn "工作区根" server/*/src/main --include='*.java' | grep -v -E "^\S+:[0-9]+: \*" | grep -E "ZoneLog|throw|@Schema|@Operation" | wc -l` → 期望 `0`（对外字符串已清零；纯注释除外）
Run: `cd server && mvn -q -pl zone-llm-gateway-common test -Dtest='SensitiveMaskerTest' -Dsurefire.failIfNoSpecifiedTests=false`
Expected: `LOCAL-KEPT`；文案计数 `0`；单测绿。

- [ ] **Step 3: Commit**

```bash
git add -A
git commit -m "docs: 开源发布面——许可证/双语 README/贡献与安全策略/更新日志/部署指南；工具目录退出版本库"
```

---

### Task 15: suite 正式版钉定与干净构建验证

**Files:**
- Modify: `server/pom.xml`（`zone-middleware.version` → `1.0.1`；`<repositories>` 增 `zone-middleware-releases` → `https://shoanjen.github.io/zone-middleware-support/maven-repo`）

**Interfaces:**
- Consumes: 已上线的 suite 1.0.1（tag `v1.0.1`，2026-12-14 发布）。
- Produces: 对外可构建性成立——空仓库 + 无镜像 settings 下全量 verify 通过；同时补齐 9 条集成测试在 1.0.1 **正式版**下的结论（此前仅 SNAPSHOT 实测、且撞库未决）。

- [ ] **Step 1: Pin the version**

`<properties>` 改版本；`<repositories>`（父 pom 项目级）：

```xml
<repository>
    <id>zone-middleware-releases</id>
    <url>https://shoanjen.github.io/zone-middleware-support/maven-repo</url>
    <releases><enabled>true</enabled></releases>
    <snapshots><enabled>false</enabled></snapshots>
</repository>
```

- [ ] **Step 2: Clean-environment full verify**

Run:
```bash
cat > /tmp/gw-b1-settings.xml <<'EOF'
<settings xmlns="http://maven.apache.org/SETTINGS/1.2.0"/>
EOF
cd server && mvn -B -s /tmp/gw-b1-settings.xml -Dmaven.repo.local=/tmp/gw-b1-clean-m2 \
  clean verify -Dgw.it.db-name=zone_llm_gateway_test_b1 -Dgw.it.redis-db=10
```
Expected: `BUILD SUCCESS`，全部测试（含 243 条既有 + 本批新增 + 集成）通过——suite 1.0.1 从 Pages 仓库解析，其余构件从 Central 解析，本地缓存为零。任何解析失败即本任务未完成。

- [ ] **Step 3: Commit**

```bash
git add server/pom.xml
git commit -m "build: 钉定 suite 1.0.1 正式版，声明自建 Maven 仓库"
```

---

### Task 16: 持续集成与发布工作流

**Files:**
- Create: `.github/workflows/ci.yml`（单 job：services mysql:8.4（`MYSQL_ROOT_PASSWORD: rootroot`，映射 3306）+ redis:7（映射 6379）；setup-java 21 + maven cache；`pnpm@9.15.9` 前端 install/test/build；`mvn -B verify -Dgw.it.db-name=zone_llm_gateway_ci -Dgw.it.redis-db=5`；随后 `-Pconsole` package 证控制台进 jar；`docker build` 不推送）
- Create: `.github/workflows/release.yml`（`on: push: tags: v*`；`permissions: packages: write`；build console jar → `docker/build-push-action` 推 `ghcr.io/shoanjen/zone-llm-gateway`（tag 与 latest）→ 上传 jar 至 Release 草稿）

**Interfaces:**
- Produces: 合并请求上全量检查可跑；打 tag 出镜像与 Release 草稿（GHCR 写权限需 owner 在仓库设置开启——设计 §10 待办）。

- [ ] **Step 1: Write the workflows**（镜像构建在 ci 与 release 共用同一 Dockerfile；release 的 jar 即 console jar）
- [ ] **Step 2: Verify**

Run: `python3 -c "import yaml,sys;[yaml.safe_load(open(f)) for f in ['.github/workflows/ci.yml','.github/workflows/release.yml']];print('YAML-OK')"`
Expected: `YAML-OK`。工作流的运行时正确性由 owner 首次推送验证（分支不推送，见 Global Constraints）。

- [ ] **Step 3: Commit**

```bash
git add .github
git commit -m "ci: 合并请求全量检查与 tag 发布流水线（镜像到 GHCR + Release 草稿）"
```

---

### Task 17: 终验收与台账

**Files:**
- Modify: `AGENTS.md`（项目速览备注末尾追加本批登记）
- Modify: `docs/superpowers/specs/2026-12-13-open-source-adoption-design.md`（状态改「已交付」）

- [ ] **Step 1: Full local suites**

Run: `cd server && mvn -q clean test -Dgw.it.db-name=zone_llm_gateway_test_b1 -Dgw.it.redis-db=10`
Expected: `BUILD SUCCESS`，无失败无错误（含 ArchUnit 七条 + 全部集成用例）。

Run: `cd web && pnpm test && pnpm build`
Expected: 全绿 + tsc/build 零错。

- [ ] **Step 2: e2e against a branch-built instance**

Run:
```bash
# 8299 双重检查（lsof + 本项目登记段 8200-8299 内取用）
lsof -nP -iTCP:8299 -sTCP:LISTEN && { echo 端口被占; exit 1; }
cd server && mvn -q -pl zone-llm-gateway-bootstrap -am package -DskipTests
JAR=$(ls -t zone-llm-gateway-bootstrap/target/zone-llm-gateway-bootstrap-*.jar | grep -v original | head -1)
(java -jar "$JAR" --server.port=8299 > /tmp/gw-b1-e2e.log 2>&1 &) && sleep 25
BASE=http://localhost:8299 ADMIN_PASSWORD=<dev 库管理员密码> bash scripts/e2e.sh
# 结束杀掉 8299 实例
```
Expected: e2e 九步全过（分支实例连共享 dev 库——与批 0 同一模式；管理员密码沿用 dev 库现状）。

- [ ] **Step 3: prod fail-fast + compose smoke**

Run（主密钥守卫运行时实证）:
```bash
DB_URL='jdbc:mysql://localhost:3306/zone_llm_gateway_test_b1?useSSL=false&allowPublicKeyRetrieval=true' \
DB_USER=root DB_PASSWORD=rootroot REDIS_HOST=localhost ZONE_SIGN_SECRET=x SPRING_PROFILES_ACTIVE=prod \
java -jar "$JAR" --server.port=0 2>&1 | grep -q "LLM_GW_MASTER_KEY" && echo FAIL-FAST-OK
```
Expected: 无 `LLM_GW_MASTER_KEY` 时启动失败且消息点名该变量（`FAIL-FAST-OK`）。

Run（compose 一键起）:
```bash
cp .env.example /tmp/gw-b1.env
# 临时 .env 填真实值（MYSQL_ROOT_PASSWORD=gw-b1、admin 密码、openssl rand 生成的两个密钥、LLM_GW_DEMO_SEED=true、GATEWAY_PORT=8216）
GATEWAY_PORT=8216 docker compose --env-file /tmp/gw-b1.env up -d --build
sleep 90  # 等 health
curl -s http://localhost:8216/ | grep -q 控制台
curl -s http://localhost:8216/api/console/v1/config | grep -q signSecret
curl -s http://localhost:8216/apps | grep -q 控制台        # 深层路由回退
# 签名登录 + 演示数据导入（内联 python 签名助手，同 e2e.sh 的算法）：
#   POST /api/admin/v1/auth/login → 令牌；POST /api/admin/v1/demo/import → {"created":true}
docker compose --env-file /tmp/gw-b1.env down -v   # 清理本批创建的卷
rm /tmp/gw-b1.env
```
Expected: 控制台可达、配置端点可见、深层路由回退、登录成功且演示数据 `created:true`；compose 全程不碰本机 3306/6379/8215。

- [ ] **Step 4: 超上限路由名验证（compose 库内完成）**

在 compose 的 MySQL 里直接注入 600 条 `gw_route`（alias `cap600-001..600`），把 `demo-app` 的 `default_route_id` 指到第 600 条，签名调用 `POST /api/admin/v1/apps/page` 断言返回行含第 600 条路由名；随后 `docker compose down -v` 销毁数据。

- [ ] **Step 5: Ledger and commit**

- `AGENTS.md` 追加本批登记（改动点/测试数量/验证结果/「无端口、密钥、中间件变动」/新增端点两条/环境变量清单）；设计稿状态改「已交付」。
- 提交：

```bash
git add -A
git commit -m "docs: 批 1 开源适配收尾——台账登记与终验收"
```

- 收尾（分支合并由 owner 决定）：提示 owner——合并前备份 `.claude`/`.qoder`/`.specify`（git 已改为不跟踪，合并会把它们从主工作区删除）；合并后放回；仓库转公开与 GHCR 权限见设计 §10。

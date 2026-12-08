# 渠道与模型页表格化 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 渠道与模型页从双列卡片改为单行表格 + 模型工作台抽屉（KeysDrawer 同构），模型走新增的 `POST /models/page` 后端分页，渠道列支持显隐自定义（localStorage）。

**Architecture:** 后端沿动作式 POST 全规范补一个分页端点（domain 仓储 → service → web 薄壳），`ChannelRes` 加 `modelCount` 字段承接表格「模型 N」列（使前端能砍掉加载时的逐渠道 N+1）；前端 Channels.tsx 重构为 gw-table + antd Popover 列设置 + 新组件 ModelsDrawer.tsx。

**Tech Stack:** Java 21 / Spring Boot 3.5 / MyBatis-Plus / fastjson2（禁 jackson）/ ZoneResult+BIZ 码 / React 18 + antd 5 + 手写 gw-table。

**Spec:** `docs/superpowers/specs/2026-12-07-channels-table-design.md`

## Global Constraints

- 管理面前缀 `/api/admin/v1`（application.yml path-prefix）；新端点继承 ChannelController 类级 `@ZoneSignCheck(requireLogin = true)`，不加 @Audited（审计链已退役、注解惰性留任）
- JSON 统一 fastjson2，禁 jackson；新依赖零新增
- Req extends PageReq（→ BaseRequest，stamp 字段继承）；Res 用既有 `PageRes<T>`/`ModelRes`；禁止 entity/Map 泄漏出 service
- ArchUnit 七条必须全绿（service 不依赖 spring-webmvc；web 不触 domain.repository/entity）
- size 钳制在仓储层 `Math.min(size, 200)`（PageReq javadoc 契约）；分页基类缺省 page=1/size=20
- 前端签名经 `client.ts` 既有通道自动 stamp，新端点前端零额外接线
- 提交策略：本仓库无逐批提交惯例（工作区常驻未提交变更），**默认不执行 git commit**；owner 明确要求入库时才提交
- 集成/单测禁用虚拟线程为既有 surefire 配置，不新增配置；测试基线当前 183 全绿，只增不减

## Review Focus

按输入类别列出最可能咬人的五项，每项钉一个测试（归所属任务）：

1. **channelId 不存在** → `requireById` 抛 DATA_NOT_FOUND（管理面翻译 BIZ-4004），不落 SYS-9999 → Task 3 `modelsPage_shouldThrowWhenChannelMissing`
2. **未知 capability 值**（如 `"audio"`）→ 精确 eq 匹配返回空页，不抛异常不炸 SQL → Task 2 infra 测试断言 eq 条件
3. **keyword 首尾空格**（`" glm "`）→ 仓储 trim，空串不过滤 → Task 2 infra 测试断言 LIKE 条件与 trim
4. **size 超大**（9999）→ 钳制 200 → Task 2 infra 测试断言 Page 参数
5. **localStorage 脏数据**（非 JSON / 未知列 code）→ 解析失败或白名单外交集后回退全显，页面不白屏 → Task 6 走查步骤 + 防御性解析代码

---

### Task 1: 原型先行——channels.html 表格 + 抽屉形态

**Files:**
- Modify: `prototype/pages/channels.html`（279 行，现有渠道卡片 + 新建模型弹层）

**Interfaces:**
- Produces: 表格/抽屉/列设置的视觉契约（1:1 还原基准），Task 5/6 按此实现

- [ ] **Step 1: 主内容区渠道双列卡片改为 gw-table 单行表格**

列：`状态(灯+文字) | 名称 | 编码 | 厂商 | 接口地址 | 凭据 | 模型 N › | 操作(探测/克隆/编辑/启停/删除)`；状态列沿用现有四态灯色；「模型 N ›」可点样式；操作列右对齐。顶部工具条：搜索框 + 「列设置」按钮（齿轮图标）+ 批量探测 + 新建渠道。

- [ ] **Step 2: 增加「模型工作台」抽屉区块（右侧滑出 760px）**

标题「模型工作台 · 渠道名 code」；工具行：模型名搜索 + 能力 Segmented（全部/对话/视觉/向量）；模型表（上游模型/能力/上下文/单价 元/M 入出/状态/编辑/删除）+ 右下「新增模型」；底部分页条（10/20/50）。复用页面既有「新建模型弹层」区块。

- [ ] **Step 3: 增加列设置 Popover 区块**

checkbox 列表六项：名称、编码、厂商、接口地址、凭据、模型（状态/操作标注「固定」不可关）。

- [ ] **Step 4: 浏览器打开原型走查（含 drawer/modal 交互态）**

Run: 浏览器打开 `prototype/pages/channels.html`
Expected: 表格形态成立、抽屉能开、列设置能勾；视觉与 KeysDrawer/Apps 表格页同族

### Task 2: 后端契约——ModelsPageReq + ModelRepository 分页/计数 + infra 实现

**Files:**
- Create: `server/zone-llm-gateway-service/src/main/java/com/zone/llmgateway/service/request/ModelsPageReq.java`
- Modify: `server/zone-llm-gateway-domain/src/main/java/com/zone/llmgateway/domain/repository/ModelRepository.java`
- Modify: `server/zone-llm-gateway-infrastructure/src/main/java/com/zone/llmgateway/infrastructure/persistence/repository/ModelRepositoryImpl.java`
- Test: Create `server/zone-llm-gateway-infrastructure/src/test/java/com/zone/llmgateway/infrastructure/persistence/repository/ModelRepositoryImplPageTest.java`（TableInfo 预热与 getSqlSegment 断言手法照抄 `GovernanceRepositoriesTest`）

**Interfaces:**
- Produces: `ModelRepository.pageByChannel(ModelPageQuery): PageResult<Model>`、`ModelRepository.countByChannel(): Map<Long,Long>`、嵌套 `record ModelPageQuery(Long channelId, long page, long size, String keyword, String capability)`；`ModelsPageReq(getChannelId()/getKeyword()/getCapability())` —— Task 3/4 消费

- [ ] **Step 1: 写 infra 失败测试**（mock `GwModelMapper`，capture wrapper 断言 getSqlSegment）

```java
// 四个用例：
// 1) pageByChannel 含 channelId eq + keyword " glm " trim 后 modelName LIKE
// 2) capability="chat" → capability eq；capability="audio"（无匹配）仅空页语义，SQL 仍 eq 不抛
// 3) size=9999 → selectPage 收到 Page(page, 200)
// 4) keyword=null → SQL 无 LIKE 段
```

- [ ] **Step 2: 跑测试确认失败**

Run: `mvn -pl zone-llm-gateway-infrastructure test -Dtest=ModelRepositoryImplPageTest`
Expected: FAIL（pageByChannel/countByChannel 不存在）

- [ ] **Step 3: 实现 ModelsPageReq**

```java
public class ModelsPageReq extends PageReq {
    @NotNull(message = "channelId 必填") @Schema(description = "所属渠道 id")
    private Long channelId;
    @Schema(description = "关键字（模型名模糊匹配）") private String keyword;
    @Schema(description = "能力过滤（chat/vision/embedding，可选）") private String capability;
}
```
（@Data + @EqualsAndHashCode(callSuper=true) + @Schema 类注解，照抄 KeyPageReq）

- [ ] **Step 4: 实现 domain 接口两方法 + ModelPageQuery record**（javadoc 风格照 ModelRepository 现有方法，@throws 标 DATA_NOT_FOUND→BIZ-4004）

- [ ] **Step 5: 实现 ModelRepositoryImpl**（`pageByChannel` 照抄 `ApiKeyRepositoryImpl.pageByApp` 手法：LambdaQueryWrapper eq channelId + `like(!kw.isEmpty(), GwModelDO::getModelName, kw)` + `eq(capability 非空, GwModelDO::getCapability, capability)` + `orderByAsc(GwModelDO::getId)`；`selectPage(new Page<>(q.page(), Math.min(q.size(), 200)), qw)`；`GwModelTranslator::toEntity` → `new PageResult<>(records, p.getTotal())`。`countByChannel` 照抄同类 `countByApp`：QueryWrapper select `channel_id`,`COUNT(*) AS cnt` groupBy）

- [ ] **Step 6: 跑 infra 测试 + ArchUnit 全绿**

Run: `mvn -pl zone-llm-gateway-infrastructure test`（bootstrap ArchUnit 在 Task 7 全量跑）
Expected: PASS

### Task 3: 服务层——pageModels + ChannelRes.modelCount

**Files:**
- Modify: `server/zone-llm-gateway-service/src/main/java/com/zone/llmgateway/service/response/ChannelRes.java`（末尾加 `@Schema(description="渠道下模型数") long modelCount` 组件——JSON 字段新增，向后兼容）
- Modify: `server/zone-llm-gateway-service/src/main/java/com/zone/llmgateway/service/converter/` 下 ChannelConverter（toRes 增加 modelCount 入参；grep `toRes(` 全部调用点同步）
- Modify: `server/zone-llm-gateway-service/src/main/java/com/zone/llmgateway/service/service/ChannelAdminService.java` + `impl/ChannelAdminServiceImpl.java`
- Test: Create `server/zone-llm-gateway-service/src/test/java/com/zone/llmgateway/service/service/ChannelAdminServiceTest.java`（构造照抄 AppAdminServiceTest：mock 仓储 + `TxTestSupport.passthrough()` + 真实 converter；ChannelAdminServiceImpl 构造参数以现有 impl 字段为准）

**Interfaces:**
- Consumes: Task 2 的 `pageByChannel/countByChannel/ModelPageQuery`、`ModelsPageReq`
- Produces: `ChannelAdminService.pageModels(ModelsPageReq): PageRes<ModelRes>`；`ChannelRes` 新组件 `modelCount` —— Task 4/5/6 消费

- [ ] **Step 1: 写服务层失败测试**（先于接口实现）

```java
@Test void modelsPage_shouldFilterAndPaginate()
// req: channelId=5, keyword="glm", capability="chat"；requireById(5) 返回渠道；
// pageByChannel(new ModelPageQuery(5L,1,20,"glm","chat")) 返回 1 条 status=1 模型；
// 断言 out.total()==1 && records.get(0).modelName()
@Test void modelsPage_shouldThrowWhenChannelMissing()
// requireById 抛 ZoneBusinessException(BusinessError.DATA_NOT_FOUND, "渠道不存在") → assertThrows 同异常
@Test void channelsPage_shouldCarryModelCount()
// channelRepository.page(any) 返回 1 渠道；modelRepository.countByChannel() 返回 Map.of(1L,3L)；
// 断言 result.records().get(0).modelCount()==3；无记录渠道断言 0
```

- [ ] **Step 2: 跑测试确认失败**（编译错 = 预期失败形态）

Run: `mvn -pl zone-llm-gateway-service test -Dtest=ChannelAdminServiceTest`

- [ ] **Step 3: 实现**——接口声明（javadoc 带 @param/@return/@throws DATA_NOT_FOUND→BIZ-4004）；impl 照 guard 惯例：

```java
public PageRes<ModelRes> pageModels(ModelsPageReq req) { return guard("pageModels", () -> doPageModels(req)); }
// doPageModels: channelRepository.requireById(req.getChannelId()) → pageByChannel(new ModelPageQuery(...)) → stream().map(channelConverter::toModelRes).toList() → new PageRes<>(records, result.total())
// doPage: modelRepository.countByChannel() 一次取全量计数 Map，toView(ch, counts) 传入 converter
```

- [ ] **Step 4: 跑测试确认通过**

Run: `mvn -pl zone-llm-gateway-service test -Dtest=ChannelAdminServiceTest`
Expected: PASS（3 用例）

### Task 4: Web 层——POST /models/page

**Files:**
- Modify: `server/zone-llm-gateway-web/src/main/java/com/zone/llmgateway/web/controller/ChannelController.java`（models GET 方法之后插入）

**Interfaces:**
- Consumes: Task 3 `channelAdminService.pageModels(ModelsPageReq)`
- Produces: `POST /models/page` → `ZoneResult<PageRes<ModelRes>>`（前端契约）

- [ ] **Step 1: 加端点**（javadoc + @Operation summary 与 javadoc 同文；无 @Audited；类级 @ZoneSignCheck 已覆盖）

```java
/** 模型分页：按渠道 + 关键字/能力检索（模型工作台数据源）。 */
@Operation(summary = "模型分页：按渠道/关键字/能力检索（模型工作台）")
@PostMapping("/models/page")
public ZoneResult<PageRes<ModelRes>> pageModels(@Valid @RequestBody ModelsPageReq req) {
    return ZoneResult.ok(channelAdminService.pageModels(req));
}
```

- [ ] **Step 2: 编译 + web 模块既有测试回归**

Run: `mvn -pl zone-llm-gateway-web -am test`
Expected: 全绿（web 既有 7 测不受影响）

### Task 5: 前端模型工作台抽屉——ModelsDrawer.tsx

**Files:**
- Create: `web/src/components/ModelsDrawer.tsx`
- Modify: `web/src/pages/Channels.tsx`（删 `Model` 接口、`CAPABILITIES`、`ModelFields`、`models` state、卡片内模型子表与相关 handler——全部迁入本组件）

**Interfaces:**
- Consumes: Task 4 `POST /models/page`（client.ts 自动签名）；KeysDrawer 的抽屉/表格/防抖结构范式
- Produces: `export interface ModelRow { id:number; channelId:number; modelName:string; capability:string; contextLength?:number; priceIn:number; priceOut:number; status:number; remark?:string }`；`export default function ModelsDrawer({ channel, open, onClose, onChanged }: { channel: { id:number; code:string; name:string } | null; open:boolean; onClose:()=>void; onChanged:()=>void })` —— Task 6 消费

- [ ] **Step 1: 迁移与新建**——`Model`→`ModelRow`、`CAPABILITIES`、`ModelFields` 原样迁入；load() 改分页：

```tsx
const out = await api<{ total: number; records: ModelRow[] }>('POST', '/models/page', {
  channelId: channel.id, page, size,
  keyword: search || undefined,
  capability: capFilter === 'all' ? undefined : capFilter,
});
```

- [ ] **Step 2: 组装抽屉**——结构逐块照抄 KeysDrawer：open 重置分页/筛选 effect、keyword 300ms debounce、gw-table（上游模型/能力/上下文/单价 元/M（入/出）/状态/操作 编辑 删除——行渲染从 Channels 卡片子表原样搬）、Pager sizes `['10','20','50','100']`、右上「新增模型」+ 新建/编辑模型 Modal（ModelFields + 既有 submitCreateModel/saveModelEdit/removeModel/removeModel 逻辑与文案原样迁移）、标题「模型工作台 · {name} <code>{code}</code>」宽度 760

- [ ] **Step 3: tsc 绿**

Run: `cd web && pnpm exec tsc --noEmit`（此时 Channels.tsx 尚未接线，允许临时 import 报错则先完成 Task 6 Step 1 再验）
Expected: PASS

### Task 6: 前端渠道表格化——Channels.tsx 重构

**Files:**
- Modify: `web/src/pages/Channels.tsx`

**Interfaces:**
- Consumes: Task 5 `ModelsDrawer`/`ModelRow`；Task 3 `ChannelRes.modelCount`（前端 `Channel` 接口加 `modelCount?: number`）

- [ ] **Step 1: 渠道列表卡片 → gw-table**（对齐 Task 1 原型）

列定义含 render：状态（StatusDot+文字，沿用 `toState/stateColor`）、名称、编码（mono chip）、厂商（badge）、接口地址（mono 省略）、凭据（`c.credentialMasked` mono）、模型（`{c.modelCount ?? 0} ›` 可点开抽屉）、操作（探测/克隆/编辑/启停/删除五 btn-ghost/btn-danger 小按钮右对齐——原 handler 全复用）。

- [ ] **Step 2: 列设置**——`hiddenCols` state + 防御性读取与持久化：

```tsx
const COLUMN_CODES = ['name','code','provider','baseUrl','credential','models'] as const;
const [hiddenCols, setHiddenCols] = useState<string[]>(() => {
  try {
    const saved = JSON.parse(localStorage.getItem('gw.channels.columns') ?? '[]');
    return Array.isArray(saved) ? saved.filter((c: string) => (COLUMN_CODES as readonly string[]).includes(c)) : [];
  } catch { return []; }
});
const toggleCol = (c: string) => setHiddenCols(p => {
  const next = p.includes(c) ? p.filter(x => x !== c) : [...p, c];
  localStorage.setItem('gw.channels.columns', JSON.stringify(next));
  return next;
});
```
顶栏「列设置」= antd `Popover` + `Checkbox.Group`（六项勾选，状态/操作写死不动）；空态/分页 sizes 改 `['10','20','50','100']`、默认 size 10；「全部展开/收起」按钮与 `expanded/toggleAll/allExpanded` 删除。

- [ ] **Step 3: 探测通知化 + 接线抽屉**——删 `probeResults` 卡片横条，`probe(id)` 结果改 `message.success(\`在线 ${r.latency}ms\`)` / `message.warning(\`离线 ${r.reason ?? ''}\`)`（保留 2.5s 免打扰逻辑可删）；`models` state 与 load() 的逐渠道 GET 循环删除（计数走 `modelCount`）；`openEdit/probeAll/clone/toggle/remove/submitCreate/submitEdit` 与渠道弹窗原样保留；底部挂 `<ModelsDrawer channel={modelsFor} open={!!modelsFor} onClose={() => setModelsFor(null)} onChanged={load} />`

- [ ] **Step 4: tsc + dev 走查**

Run: `cd web && pnpm exec tsc --noEmit`
Expected: PASS；浏览器：表格渲染、抽屉开合、列勾选刷新后保持、脏 localStorage（手填 `gw.channels.columns='abc'`）不白屏

### Task 7: e2e 增步 + 全量验收

**Files:**
- Modify: `scripts/e2e.sh`（步骤 2 与 3 之间插入）

- [ ] **Step 1: e2e 插模型分页步骤**（复用 `signed_admin` 助手与 TOKEN）

```bash
echo "== 2.5 模型分页（管理面签名，POST /models/page）=="
signed_admin POST /api/admin/v1/models/page "$TOKEN" '{"channelId":1,"page":1,"size":10,"keyword":"glm"}' | python3 -c "import sys,json; r=json.load(sys.stdin); assert r['code']=='200', r; assert isinstance(r['data']['records'],list); print('models page ok, total=', r['data']['total'])"
```
（channelId 以 e2e 环境实际渠道为准，必要时先经 `/channels/page` 取真实 id）

- [ ] **Step 2: 后端全量回归**

Run: `mvn clean test`
Expected: 183+ 全绿（新增 infra 4 + service 3）；ArchUnit 七条过

- [ ] **Step 3: 前端 + 契约回归**

Run: `cd web && pnpm exec tsc --noEmit && pnpm build`
Expected: 零错误

- [ ] **Step 4: 浏览器全链路走查**（对照 Review Focus 1/5 项）

清单：渠道表格渲染与 modelCount 列 → 抽屉搜索「glm」/能力筛选切 vision/分页翻页 → 新增/编辑/删除模型回显 → 列设置勾选 + 刷新保持 + 脏数据回退 → 单渠道探测 message 通知 → 批量探测 → 新建/编辑渠道弹窗回归 → 登录/签名链不受影响（裸调 /models/page 无签名 401）

- [ ] **Step 5: e2e 七步+1 全过（真实 zhipu）**

Run: `bash scripts/e2e.sh`
Expected: 步骤 2.5 断言通过、既有七步不回归

# Phase 1 Contracts: 前端（React 控制台）

> 栈与既有约定不变：React 18 + Vite + TS + antd 5，路由 react-router，调用统一走 `api/client.ts`（签名 stamp 自动注入 + Zone-Auth-Token 头），中文界面，v6 视觉令牌，原型先行（prototype/pages 同步镜像新增页面后再 1:1 实现——项目固定工作流）。

## 路由变更（App.tsx）

```text
/login            登录页（扩展身份源按钮）
/login/callback   新增：OAuth 回集中转（读 ?source&code → POST /auth/oauth/login → 落 token → 跳目标页）
/setup            新增：初始化向导（无登录态页面，成员表非空时访问自动跳 /login）
/portal           新增：自助门户（普通成员/团队管理员默认首页；平台管理员默认仍 /dashboard）
/members          新增：成员名册（成员表格 + 团队管理 Tab；平台管理员可见）
                  既有路由全部不动（/dashboard /apps /channels /providers /routes /stats /playground）
```

## 菜单与角色可见性（Shell.tsx）

| 菜单 | 平台管理员 | 团队管理员 | 普通成员 | 只读 |
|------|-----------|-----------|---------|------|
| 总览 Dashboard | ✓ | ✓（限本团队聚合） | ✗ | ✓ |
| 项目与密钥（原「应用与密钥」更名） | ✓ | ✓（限本团队） | ✗（走门户） | ✓ 只读 |
| 渠道 / 厂商 / 路由 | ✓ | ✗ | ✗ | ✓ 只读 |
| 统计 | ✓ | ✓（限本团队） | ✗（走门户） | ✓ |
| Playground | ✓ | ✓ | ✓ | ✗ |
| 成员与团队 | ✓ | ✓（本团队范围） | ✗ | ✗ |
| 身份源 | ✓ | ✗ | ✗ | ✗ |
| 自助门户 | ✓ | ✓ | ✓ | ✗ |

- 菜单渲染依据 `/auth/me` 的 `globalRole` + `teams[].teamRole`；只读角色写操作按钮隐藏 + 接口层 BIZ-4003 兜底；
- 403 处理：client.ts 拦截 BIZ-4003 → message 提示「无权限」，不登出、不跳转。

## 登录页（Login.tsx 扩展）

1. 本地表单（账号+密码）不变；
2. 新增身份源按钮区：`GET /auth/identity-sources`（免登录态）渲染已启用源（飞书/企微/钉钉图标按钮），点击跳对应授权页（redirect_uri = `<origin>/login/callback`）；
3. `/setup/status` 返回 `initialized=false` 时访问任何受控页面 → 重定向 `/setup`。

## 初始化向导（Setup.tsx，三步）

- 步骤 1 创建超管：账号/姓名/密码（密码强度提示 8–72 字节）→ `POST /setup/admin` → 返回 token 直接落地登录态；
- 步骤 2 配置身份源（可选，可跳过）：选类型 → 填凭据 + redirect_uri（自动带出 origin）→ `POST /setup/identity-source`（连通性失败展示原因，可跳过）；
- 步骤 3 完成页：进入控制台入口；已完成部署（initialized=true）访问 /setup → 跳 /login；
- 向导中断：刷新/关闭后再次进入仍在 /setup（后端状态=零成员，幂等）。

## 自助门户（Portal.tsx）

- 概览卡：我的密钥数、今日/本月 tokens、配额余量进度（复用 Apps 页既有进度令牌）；
- 密钥表格：签发（弹窗选项目→名称→一次性明文）、启停、删除（复用 KeysDrawer 行为令牌）；
- 模型目录表：alias/能力/上下文长度 + 每行「复制接入示例」（`/portal/code-samples` 三语言 Tab 弹窗，复用既有示例弹窗组件）；
- 全部调用走 `/portal/**`（无跨团队数据出现）。

## 成员名册（Members.tsx）

- 双 Tab：成员 / 团队；
- 成员表格：状态灯/姓名/账号/手机号/邮箱/全局角色/团队（药丸多值）/来源/最近登录/密钥数/操作（启停、编辑、团队归属、移交密钥、重置密码、绑定身份）；
- 团队表格：编码/名称/状态/来源/成员数/项目数/操作（启停、删除、成员角色）；
- 移交密钥：双人选择弹窗（from 固定、to 选择）→ 结果计数 toast；
- 停用成员：确认弹层明示"其 N 把密钥将同步停用、会话将被踢下线"（FR-008 可预期性）。

## 身份源页（IdentitySources.tsx，平台管理员）

- 三家卡片（飞书/企微/钉钉）：启用开关、凭据掩码、redirect_uri 复制、同步间隔、「测试连接」、「立即同步」；
- 同步历史表：时间/来源/触发方式/状态/五项计数（部门新增·停用、成员新增·更新·停用、密钥停用）/耗时。

## 测试约定

- vitest：向导流程、登录页身份源渲染、门户范围（本团队外项目不可见）、名册启停确认文案、菜单角色可见性矩阵（mock `/auth/me`）；
- antd portal（Modal/message）手动清理沿用 `src/test/setup.ts` 约定；
- tsc + build 零错误为交付门禁（既有基线）。

/**
 * 上游厂商数据源：优先读管理面 GET /api/admin/v1/providers（厂商管理页维护），
 * 接口失败/加载中时退化为内置 fallback 清单（canonical 值与后端 seed.sql 一致），保证渠道表单下拉不空白。
 */
export interface ProviderRecord {
  id?: number;
  code: string;
  displayName: string;
  adapter: string;
  baseUrl?: string | null;
  envKey?: string | null;
  status: number;
  remark?: string | null;
}

/** 离线 fallback（仅当厂商接口不可用时使用） */
export const FALLBACK_PROVIDERS: ProviderRecord[] = [
  { code: 'zhipu', displayName: '智谱', adapter: 'zhipu', baseUrl: 'https://open.bigmodel.cn/api/paas/v4', envKey: 'ZHIPU_API_KEY', status: 1 },
  { code: 'deepseek', displayName: '深度求索', adapter: 'deepseek', baseUrl: 'https://api.deepseek.com', envKey: 'DEEPSEEK_API_KEY', status: 1 },
  { code: 'siliconflow', displayName: '硅基流动', adapter: 'siliconflow', baseUrl: 'https://api.siliconflow.cn/v1', envKey: 'SILICONFLOW_API_KEY', status: 1 },
  { code: 'openai_compat', displayName: 'OpenAI 兼容', adapter: 'openai_compat', baseUrl: 'https://api.example.com/v1', envKey: 'OPENAI_API_KEY', status: 1 },
  { code: 'mock', displayName: 'Mock 模拟', adapter: 'mock', baseUrl: '', envKey: '', status: 1 },
];

/** @deprecated 兼容旧引用：fallback 清单的 code 列表 */
export const PROVIDERS = FALLBACK_PROVIDERS.map((p) => p.code) as readonly string[];
export type Provider = (typeof PROVIDERS)[number];

/** 单条厂商的占位元数据（base_url / 凭据变量名），未知 code 兜底为 openai_compat */
export const providerMeta = (code: string): { cn: string; baseUrl: string; envKey: string } => {
  const hit = FALLBACK_PROVIDERS.find((p) => p.code === code);
  if (hit) return { cn: hit.displayName, baseUrl: hit.baseUrl ?? '', envKey: hit.envKey ?? '' };
  return { cn: 'OpenAI 兼容', baseUrl: 'https://api.example.com/v1', envKey: 'OPENAI_API_KEY' };
};

/** 从厂商记录取占位（渠道表单联动用）；记录缺失时退化为 providerMeta */
export const metaOf = (p: ProviderRecord | undefined, code: string): { cn: string; baseUrl: string; envKey: string } => {
  if (!p) return providerMeta(code);
  return { cn: p.displayName, baseUrl: p.baseUrl ?? '', envKey: p.envKey ?? '' };
};

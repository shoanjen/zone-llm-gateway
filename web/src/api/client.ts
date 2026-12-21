import axios from 'axios';
import { applySign } from './sign';

/** 管理面协议：版本化前缀 /api/admin/v1 + 动作式 POST（/apps/page|create|update|delete，admin-api-protocol）；白名单 GET 见控制器。
 * 管理面统一返回体 ZoneResult<T>（success/code/message/data 与旧 Result 同形，timestamp 为二方包新增字段） */
export interface Result<T> {
  success: boolean;
  code: string;
  message: string;
  data: T;
  timestamp?: number;
}

const client = axios.create({ baseURL: '/api/admin/v1', timeout: 30000 });

client.interceptors.request.use((cfg) => {
  const token = localStorage.getItem('gw_token');
  if (token) cfg.headers['Zone-Auth-Token'] = token; // suite 会话令牌（可吊销，suite-auth-migration）
  return cfg;
});

client.interceptors.response.use(
  (resp) => {
    const r = resp.data as Result<unknown>;
    if (r && r.success === false) {
      // 权限不足：BIZ-4003 拒绝但不登出不跳转（RBAC，批 2 US3）；错误文案由调用方 catch 展示
      if (r.code === 'BIZ-4003') {
        return Promise.reject(new Error(r.message || '当前角色无权限执行该操作'));
      }
      // 会话失效：BIZ-4002（错误码登记见 docs/错误码登记.md，旧字符串码 unauthorized 已切换）
      if (r.code === 'BIZ-4002') {
        localStorage.removeItem('gw_token');
        if (!location.pathname.includes('/login')) location.href = '/login';
      }
      return Promise.reject(new Error(r.message || r.code));
    }
    return resp;
  },
  (err) => {
    if (err.response?.status === 401) {
      localStorage.removeItem('gw_token');
      if (!location.pathname.includes('/login')) location.href = '/login';
      // 后端 401（登录失败/会话过期）带 ZoneResult.message（如「…N 秒后重试」），透传给页面展示
      const body = err.response?.data as Result<unknown> | undefined;
      return Promise.reject(new Error(body?.message || '未登录或会话已过期'));
    }
    return Promise.reject(err);
  },
);

export async function api<T>(method: string, path: string, data?: unknown): Promise<T> {
  // Zone 接口签名（api-sign-auth）：stamp 注入 body/query，签名经 Zone-Access-Token 头携带
  const signed = applySign(method, path, data);
  const isGet = method.toUpperCase() === 'GET';
  const resp = await client.request<Result<T>>({
    method,
    url: signed.url,
    data: isGet ? undefined : signed.data,
    headers: { 'Zone-Access-Token': signed.sign },
  });
  return resp.data.data;
}

/** 签名文件下载（GET blob；window.open 无法携带 Zone-Access-Token 头） */
export async function downloadFile(path: string, fallbackName: string): Promise<void> {
  const signed = applySign('GET', path);
  const resp = await client.get(signed.url, {
    responseType: 'blob',
    headers: { 'Zone-Access-Token': signed.sign },
  });
  const dispo = String(resp.headers?.['content-disposition'] ?? '');
  const name = /filename=([^;]+)/.exec(dispo)?.[1]?.trim() ?? fallbackName;
  const url = URL.createObjectURL(resp.data as Blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = name;
  a.click();
  URL.revokeObjectURL(url);
}

// 默认导出 = api 函数（页面统一 `import api from '../api/client'`）
export default api;

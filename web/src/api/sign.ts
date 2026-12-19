/**
 * Zone 接口签名（api-sign-auth，suite ZoneSignUtils 的前端同构实现）。
 *
 * 签名串规范（与服务端 ZoneSignCheckInterceptor 逐字一致）：
 *  1. 取请求顶层全部参与参数：BaseRequest 三字段（reqId/timestamp/platform）与业务参数
 *     （POST 为 body 顶层，GET 为 query 参数）；值为 null/undefined/空串的参数剔除；
 *  2. 按参数名升序排列，以 k1=v1&k2=v2 连接；
 *  3. 末尾追加 &key=<secret>；
 *  4. MD5 → 32 位小写十六进制，经请求头 Zone-Access-Token 携带。
 *
 * 嵌套对象/数组以 JSON.stringify 紧凑序列化参与（与 fastjson2 保留插入序等价）；
 * 禁止在参与参数上使用无序容器语义（本函数入参即发送 body 本体，天然保序）。
 */
import { md5 } from '../utils/md5';

/** 双端共享签名密钥（服务端 zone.middleware.security.sign.secret 下发同值；生产经环境覆盖）。
 * 缺省链：运行时下发（runtimeConfig fetchConsoleConfig）→ 构建期 VITE_ZONE_SIGN_SECRET → 开发默认值。 */
let SIGN_SECRET: string =
  (import.meta.env?.VITE_ZONE_SIGN_SECRET as string | undefined) ?? 'zone-gw-sign-2026-dev';

/** 注入运行时下发的签名密钥（GET /api/console/v1/config；fetchConsoleConfig 调用） */
export function setSignSecret(secret: string): void {
  if (secret && secret !== SIGN_SECRET) SIGN_SECRET = secret;
}

/** 生成 32 位字母数字 reqId（nonce 防重放：每请求必须唯一） */
export function randomReqId(): string {
  let s = '';
  for (let i = 0; i < 32; i++) {
    s += 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789'.charAt(
      Math.floor(Math.random() * 62),
    );
  }
  return s;
}

/** 参数值转拼串文本：字符串原样，其余类型紧凑 JSON；null/undefined/空串不参与 */
function canonicalValue(value: unknown): string | null {
  if (value === undefined || value === null) return null;
  if (typeof value === 'string') return value === '' ? null : value;
  if (typeof value === 'number' || typeof value === 'boolean') return String(value);
  return JSON.stringify(value);
}

/** 按规范计算签名 */
export function buildSign(params: Record<string, unknown>): string {
  const pairs: string[] = [];
  for (const key of Object.keys(params).sort()) {
    const value = canonicalValue(params[key]);
    if (value !== null) pairs.push(`${key}=${value}`);
  }
  pairs.push(`key=${SIGN_SECRET}`);
  return md5(pairs.join('&'));
}

/** 签名结果：注入 stamp 后的 URL / body + 签名头 */
export interface SignedRequest {
  url: string;
  data?: unknown;
  sign: string;
}

/**
 * 为请求组装签名要素：POST 将 stamp（reqId/timestamp/platform）注入 body 顶层
 * （BaseRequest 字段，服务端从 body 顶层取参与参数）；GET 注入 query。
 * stamp 本身参与签名，签名经 Zone-Access-Token 头携带。
 */
export function applySign(method: string, url: string, data?: unknown): SignedRequest {
  const stamp = { reqId: randomReqId(), timestamp: Date.now(), platform: 'web' };

  if (method.toUpperCase() === 'GET') {
    const [path, existingQuery] = url.split('?');
    const search = new URLSearchParams(existingQuery ?? '');
    const params: Record<string, unknown> = {};
    // 多值取首个（与服务端 paramValues[0] 语义一致）
    for (const [key, value] of search as URLSearchParams) {
      if (!(key in params)) params[key] = value;
    }
    Object.assign(params, stamp);
    const sign = buildSign(params);
    for (const [key, value] of Object.entries(stamp)) search.set(key, String(value));
    return { url: `${path}?${search.toString()}`, data, sign };
  }

  const body: Record<string, unknown> =
    data && typeof data === 'object' && !Array.isArray(data)
      ? { ...(data as Record<string, unknown>) }
      : {};
  Object.assign(body, stamp);
  return { url, data: body, sign: buildSign(body) };
}

/**
 * 列表取全量助手（批 1 解耦：消除前端写死 size:500 的隐性上限）。
 * 以「短页」为终止信号（records.length < PAGE_SIZE），不依赖服务端 total 的正确性；
 * 硬上限 MAX_PAGES 防坏服务端导致死循环。
 */
import api from './client';

const PAGE_SIZE = 200; // 全部仓储 size 钳制值的交集
const MAX_PAGES = 100;

/**
 * 逐页拉取直到短页或页数上限。
 *
 * @param path 动作式分页端点（如 /routes/page）
 * @param baseBody 追加的分页外查询字段（如 { channelId: 9 }）
 * @returns 全量 records（按页序拼接）
 */
export async function fetchAllPages<T>(
  path: string,
  baseBody?: Record<string, unknown>,
): Promise<T[]> {
  const out: T[] = [];
  for (let page = 1; page <= MAX_PAGES; page += 1) {
    const resp = await api<{ total: number; records: T[] }>('POST', path, {
      ...(baseBody ?? {}),
      page,
      size: PAGE_SIZE,
    });
    out.push(...(resp.records ?? []));
    if (!Array.isArray(resp.records) || resp.records.length < PAGE_SIZE) break;
  }
  return out;
}

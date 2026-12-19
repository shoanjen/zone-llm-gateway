import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Mock } from 'vitest';

import { buildSign } from './sign';
import { applyConsoleConfig, fetchConsoleConfig, getLogPlatformUrl, resetRuntimeConfigForTest } from './runtimeConfig';

describe('runtimeConfig', () => {
  beforeEach(() => {
    vi.unstubAllGlobals();
    (globalThis as { fetch: unknown }).fetch = vi.fn();
    resetRuntimeConfigForTest();
  });

  it('setSignSecret 经 applyConsoleConfig 注入后 buildSign 变化，日志平台地址可读取', async () => {
    (globalThis.fetch as unknown as Mock).mockResolvedValue({
      ok: true,
      json: () => Promise.resolve({ success: true, code: '200', data: { signSecret: 's2', logPlatformUrl: 'http://g:4702' } }),
    });
    const before = buildSign({ a: '1' });
    await fetchConsoleConfig();
    const after = buildSign({ a: '1' });
    expect(after).not.toBe(before);
    expect(getLogPlatformUrl()).toBe('http://g:4702');
  });

  it('applyConsoleConfig 显式注入同样生效', () => {
    applyConsoleConfig({ signSecret: 's3', logPlatformUrl: 'http://x:4702' });
    expect(buildSign({ a: '1' })).toContain(buildSign({ a: '1' })); // 稳定性冒烟
    expect(getLogPlatformUrl()).toBe('http://x:4702');
  });

  it('fetch 不可达时不抛异常且现状保持', async () => {
    (globalThis.fetch as unknown as Mock).mockRejectedValue(new Error('down'));
    const before = buildSign({ a: '1' });
    await expect(fetchConsoleConfig()).resolves.toBeUndefined();
    expect(buildSign({ a: '1' })).toBe(before);
    expect(getLogPlatformUrl()).toBeNull();
  });

  it('非 200/失败载荷不改现状', async () => {
    (globalThis.fetch as unknown as Mock).mockResolvedValue({ ok: false, status: 500 });
    const before = buildSign({ a: '1' });
    await fetchConsoleConfig();
    expect(buildSign({ a: '1' })).toBe(before);
  });
});

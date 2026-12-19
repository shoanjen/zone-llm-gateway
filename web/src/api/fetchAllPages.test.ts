import { describe, expect, it, vi, beforeEach } from 'vitest';
import type { Mock } from 'vitest';

vi.mock('../api/client', () => ({ default: vi.fn() }));
import api from '../api/client';
import { fetchAllPages } from './fetchAllPages';

describe('fetchAllPages', () => {
  beforeEach(() => {
    (api as Mock).mockReset();
  });

  it('concatenates pages until a short page terminates, ignoring bogus totals', async () => {
    let call = 0;
    (api as Mock).mockImplementation((_m: string, _p: string, body?: { page?: number }) => {
      call += 1;
      const page = body?.page ?? 1;
      return page === 3
        ? // total=0 但仍有记录：短页终止，不依赖 total
          { total: 0, records: [{ id: 35 }] }
        : { total: 999999, records: Array.from({ length: 200 }, (_, i) => ({ id: i })) };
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

  it('merges extra body fields into every request', async () => {
    (api as Mock).mockImplementation(() =>
      Promise.resolve({ total: 0, records: [{ id: 1 }] }));
    await fetchAllPages('/models/page', { channelId: 9 });
    expect((api as Mock).mock.calls[0][2]).toMatchObject({ channelId: 9, page: 1, size: 200 });
  });
});

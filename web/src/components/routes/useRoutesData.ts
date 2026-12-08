import { useCallback, useEffect, useRef, useState } from 'react';
import api from '../../api/client';
import type { ChannelOption, ModelRow, RouteView } from './types';

export interface RoutesData {
  routes: RouteView[];
  channels: ChannelOption[];
  models: ModelRow[];
  loading: boolean;
  /** 最近一次拉取错误（页面据此 toast；成功拉取后复位） */
  error: unknown;
  reload: () => Promise<void>;
}

const PAGE_ALL = { page: 1, size: 500 };

/** 路由/渠道并发拉取 → 逐渠道并发拉模型（实测契约：ModelsPageReq.channelId 必填，不可一次拉全量） */
export function useRoutesData(): RoutesData {
  const [routes, setRoutes] = useState<RouteView[]>([]);
  const [channels, setChannels] = useState<ChannelOption[]>([]);
  const [models, setModels] = useState<ModelRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const seq = useRef(0);

  const load = useCallback(async () => {
    const mine = ++seq.current;
    setLoading(true);
    try {
      const [rp, cp] = await Promise.all([
        api<{ total: number; records: RouteView[] }>('POST', '/routes/page', PAGE_ALL),
        api<{ total: number; records: ChannelOption[] }>('POST', '/channels/page', PAGE_ALL),
      ]);
      if (mine !== seq.current) return; // 过期响应（reload 竞态）丢弃
      setRoutes(rp.records);
      setChannels(cp.records);
      const mps = await Promise.all(
        cp.records.map((c) => api<{ total: number; records: ModelRow[] }>('POST', '/models/page', { ...PAGE_ALL, channelId: c.id })),
      );
      if (mine !== seq.current) return;
      setModels(mps.flatMap((m) => m.records));
      setError(null);
    } catch (e) {
      if (mine === seq.current) setError(e); // 错误落状态交页面 toast，不吞
    } finally {
      if (mine === seq.current) setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  return { routes, channels, models, loading, error, reload: load };
}

import { useCallback, useEffect, useRef, useState } from 'react';
import api from '../../api/client';
import { fetchAllPages } from '../../api/fetchAllPages';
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
      const [routes, channels] = await Promise.all([
        fetchAllPages<RouteView>('/routes/page'),
        fetchAllPages<ChannelOption>('/channels/page'),
      ]);
      if (mine !== seq.current) return; // 过期响应（reload 竞态）丢弃
      setRoutes(routes);
      setChannels(channels);
      const mps = await Promise.all(
        channels.map((c) => fetchAllPages<ModelRow>('/models/page', { channelId: c.id })),
      );
      if (mine !== seq.current) return;
      setModels(mps.flat());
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

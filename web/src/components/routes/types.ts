/** 画布域共享类型（字段名与管理面契约一一对应，见 specs/002-route-canvas-editor/contracts/admin-api.md） */

export interface ChannelOption {
  id: number;
  code: string;
  name: string;
  provider: string;
  status: number; // 1 启用 / 0 停用 / 2 待配置
}

export interface ModelRow {
  id: number;
  channelId: number;
  modelName: string;
  capability: string; // chat / vision / embedding
  contextLength?: number;
  priceIn: number;
  priceOut: number;
  status: number;
  remark?: string;
}

/** 编辑缓冲中的候选（priority 为派生值：入缓冲时不带，保存前按位置重排；enabled 契约字段透传） */
export interface RouteTargetDraft {
  channelId: number;
  modelId: number;
  priority?: number;
  weight: number;
  degraded: number;
  enabled?: number;
}

export type PageState = 'NO_SELECT' | 'EDITING' | 'DRAFTING';

/** 契约形态候选（routes/page 返回，含服务端 priority） */
export interface RouteTargetContract {
  channelId: number;
  modelId: number;
  priority: number;
  weight: number;
  degraded: number;
  enabled: number;
}

/** 路由视图（routes/page records 条目） */
export interface RouteView {
  id: number;
  alias: string;
  name?: string;
  maxFailover: number;
  status: number;
  remark?: string;
  refCount?: number;
  targets: RouteTargetContract[];
}

/** 编辑缓冲：基础信息 + 脱壳候选（无 priority，保存前按位置派生） */
export interface DraftState {
  alias: string;
  name: string;
  maxFailover: number;
  remark: string;
  targets: RouteTargetDraft[];
}

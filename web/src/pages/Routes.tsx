import { useEffect, useRef, useState } from 'react';
import { App } from 'antd';
import api from '../api/client';
import RouteList from '../components/routes/RouteList';
import RouteCanvas from '../components/routes/RouteCanvas';
import ModelLibrary from '../components/routes/ModelLibrary';
import { useRoutesData } from '../components/routes/useRoutesData';
import {
  toDraft, newDraft, followName, validateAlias, isDuplicateTarget,
  moveTarget, appendTarget, insertTarget,
  buildTargetsPayload, buildUpdatePayload, buildCreatePayload, inChainKeysOf,
} from '../components/routes/canvasLogic';
import type { DraftState, PageState, RouteTargetContract, RouteView } from '../components/routes/types';

/** 路由管理：三区布局（路由区/画布/模型区），拖拽组链热生效（FR-001–FR-022；specs/002-route-canvas-editor） */
export default function RoutesPage() {
  const data = useRoutesData();
  const { message, modal } = App.useApp();
  const [pageState, setPageState] = useState<PageState>('NO_SELECT');
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [draft, setDraft] = useState<DraftState | null>(null);
  const [dirty, setDirty] = useState(false);
  const [selectedNode, setSelectedNode] = useState(-1);
  const [dragType, setDragType] = useState<'model' | 'move' | null>(null);
  const nameTouched = useRef(false);

  // 数据拉取失败 → toast（hook 落 error 状态，这里统一提示）
  useEffect(() => {
    if (data.error) message.error((data.error as Error)?.message || '数据加载失败');
  }, [data.error]); // eslint-disable-line react-hooks/exhaustive-deps

  const route = data.routes.find((r) => r.id === selectedId) ?? null;

  const enterEdit = (r: RouteView) => {
    setPageState('EDITING'); setSelectedId(r.id); setDraft(toDraft(r));
    setDirty(false); setSelectedNode(-1); nameTouched.current = false;
  };
  const enterCreate = () => {
    setPageState('DRAFTING'); setSelectedId(null); setDraft(newDraft());
    setDirty(false); setSelectedNode(-1); nameTouched.current = false;
  };

  // 未保存守卫（FR-016）：dirty 时一切切换必经确认
  const guardThen = (action: () => void) => {
    if (dirty) {
      modal.confirm({
        title: '有未保存的更改',
        content: '切换路由将丢失当前画布上的修改，是否继续？',
        okText: '放弃更改并切换', cancelText: '继续编辑', okButtonProps: { danger: true },
        onOk: action,
      });
    } else action();
  };

  const pickRoute = (id: number) => {
    if (pageState === 'EDITING' && id === selectedId) return;
    guardThen(() => {
      const r = data.routes.find((x) => x.id === id);
      if (r) enterEdit(r);
    });
  };

  const onCreate = () => {
    if (pageState === 'DRAFTING') return;
    guardThen(enterCreate);
  };

  const cancelCreate = () => {
    const first = data.routes[0];
    if (first) enterEdit(first); else setPageState('NO_SELECT');
  };

  const onAliasInput = (v: string) => {
    setDraft((d) => (d ? { ...d, alias: v, name: followName(v, nameTouched.current, d.name) } : d));
    setDirty(true);
  };

  const onDraftChange = (next: DraftState) => {
    if (pageState === 'DRAFTING' && draft && next.name !== draft.name) nameTouched.current = true;
    setDraft(next);
    setDirty(true);
  };

  const toggleRoute = async (r: RouteView) => {
    try {
      await api('POST', '/routes/update', { id: r.id, status: r.status ? 0 : 1 });
      message.success(r.status ? `已停用「${r.name}」（/v1/models 同步移除）` : `已启用「${r.name}」`);
      await data.reload();
    } catch (e) { message.error((e as Error)?.message || '操作失败'); }
  };

  const deleteRoute = (r: RouteView) => {
    modal.confirm({
      title: `删除路由「${r.name}」？`,
      content: `将同时删除全部 ${r.targets.length} 个候选；下游调用该别名将返回 model_not_found。`,
      okText: '删除', okButtonProps: { danger: true },
      onOk: async () => {
        try {
          await api('POST', '/routes/delete', { id: r.id });
          message.success('已删除');
          if (r.id === selectedId) { setPageState('NO_SELECT'); setSelectedId(null); setDraft(null); setDirty(false); }
          await data.reload();
        } catch (e) { message.error((e as Error)?.message || '删除失败'); }
      },
    });
  };

  /** FR-014 保存兜底：链内 渠道×模型 不得重复 */
  const hasDuplicate = (d: DraftState) => {
    const keys = new Set(d.targets.map((t) => `${t.channelId}:${t.modelId}`));
    return keys.size !== d.targets.length;
  };

  const save = async () => {
    if (!draft) return;
    if (pageState === 'DRAFTING') {
      const err = validateAlias(draft.alias, data.routes.map((r) => r.alias));
      if (err) { message.error(err); return; }
    }
    if (draft.targets.length === 0) { message.error('空链不能保存：请先拖入至少一个候选，否则调用将返回 model_not_found'); return; }
    if (hasDuplicate(draft)) { message.warning('链中存在重复的渠道 × 模型候选'); return; }
    try {
      if (pageState === 'DRAFTING') {
        const created = await api<{ id: number; alias: string; name: string; maxFailover: number; status: number; remark?: string; refCount?: number }>('POST', '/routes/create', buildCreatePayload(draft));
        await api('POST', '/routes/targets', buildTargetsPayload(created.id, draft.targets));
        setDirty(false);
        message.success(`路由「${draft.name.trim() || draft.alias.trim()}」已创建并保存（5s 内热生效）`);
        // 本地构造保存后视图（targets 即刚提交的派生形态），随后 reload 刷新列表统计
        const view: RouteView = {
          id: created.id, alias: created.alias, name: created.name,
          maxFailover: created.maxFailover, status: created.status, remark: created.remark ?? '', refCount: created.refCount ?? 0,
          targets: buildTargetsPayload(created.id, draft.targets).targets as RouteTargetContract[],
        };
        await data.reload();
        enterEdit(view);
      } else {
        if (!route) return;
        await api('POST', '/routes/update', buildUpdatePayload(route, draft));
        await api('POST', '/routes/targets', buildTargetsPayload(route.id, draft.targets));
        setDirty(false);
        message.success((route.refCount ?? 0) > 0
          ? `已保存（${route.refCount} 个引用方 5s 内热生效）`
          : '已保存（5s 内热生效）');
        await data.reload();
      }
    } catch (e) { message.error((e as Error)?.message || '保存失败'); }
  };

  const onModelDrop = (channelId: number, modelId: number, gap: number | null) => {
    if (!draft) return;
    const targets = gap === null
      ? appendTarget(draft.targets, channelId, modelId)
      : insertTarget(draft.targets, gap, channelId, modelId);
    onDraftChange({ ...draft, targets });
    setSelectedNode(-1);
  };

  const onMoveDrop = (from: number, gap: number) => {
    if (!draft) return;
    const pos = from < gap ? gap - 1 : gap; // gap（n+1 槽位）→ 移除后的目标位次
    onDraftChange({ ...draft, targets: moveTarget(draft.targets, from, pos) });
    setSelectedNode(-1);
  };

  const onModelDragStart = (e: React.DragEvent, channelId: number, modelId: number) => {
    e.dataTransfer.setData('text/plain', `model:${channelId}:${modelId}`);
    setDragType('model');
  };

  return (
    <div style={{ padding: '20px 28px 24px', height: 'calc(100vh - 64px)' }}>
      <div className="cols">
        <RouteList
          routes={data.routes}
          selectedId={pageState === 'DRAFTING' ? 'NEW' : selectedId}
          onSelect={pickRoute}
          onToggle={toggleRoute}
          onDelete={deleteRoute}
          onCreate={onCreate}
        />
        <RouteCanvas
          state={pageState}
          route={pageState === 'EDITING' ? route : null}
          draft={draft}
          dirty={dirty}
          channels={data.channels}
          models={data.models}
          selectedNode={selectedNode}
          dragType={dragType}
          onDraftChange={onDraftChange}
          onAliasInput={onAliasInput}
          onSave={save}
          onCancelCreate={cancelCreate}
          onPickNode={(i) => setSelectedNode((s) => (s === i ? -1 : i))}
          onNodeDragStart={() => setDragType('move')}
          onDragEnd={() => setDragType(null)}
          onModelDrop={onModelDrop}
          onMoveDrop={onMoveDrop}
          onRemoveNode={(i) => {
            if (!draft) return;
            onDraftChange({ ...draft, targets: draft.targets.filter((_, j) => j !== i) });
            setSelectedNode(-1);
          }}
          onToast={(t, msg) => message[t](msg)}
        />
        <ModelLibrary
          channels={data.channels}
          models={data.models}
          inChainKeys={draft && pageState !== 'NO_SELECT' ? inChainKeysOf(draft.targets) : new Set()}
          onModelDragStart={onModelDragStart}
          onModelDragEnd={() => setDragType(null)}
        />
      </div>
    </div>
  );
}

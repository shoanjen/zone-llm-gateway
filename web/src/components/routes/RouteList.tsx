import { useState } from 'react';
import { filterRoutes } from './canvasLogic';
import type { RouteView } from './types';

interface RouteListProps {
  routes: RouteView[];
  selectedId: number | null | 'NEW';
  onSelect: (id: number) => void;
  onToggle: (r: RouteView) => void;
  onDelete: (r: RouteView) => void;
  onCreate: () => void;
}

/** 路由区：条目（状态/名称/别名/统计）+ 关键字过滤 + 行内启停/删除（FR-002/FR-003） */
export default function RouteList({ routes, selectedId, onSelect, onToggle, onDelete, onCreate }: RouteListProps) {
  const [kw, setKw] = useState('');
  const list = filterRoutes(routes, kw);
  return (
    <section className="panel routes-panel fade-up" aria-label="路由链">
      <div className="panel-head">
        <i className="fa-solid fa-diagram-project" style={{ color: 'var(--brand)', fontSize: 12 }} />
        <span className="t">路由链</span>
        <span className="cnt">{routes.length}</span>
        <span style={{ flex: 1 }} />
        <button type="button" className="btn-primary" style={{ padding: '5px 11px', fontSize: 11.5 }} onClick={onCreate} aria-label="新建路由">
          <i className="fa-solid fa-plus" />&nbsp;新建
        </button>
      </div>
      <div style={{ padding: '10px 12px' }}>
        <div className="search-box">
          <i className="fa-solid fa-magnifying-glass" />
          <input placeholder="搜索 名称 / 别名" value={kw} onChange={(e) => setKw(e.target.value)} />
        </div>
      </div>
      <div className="route-list">
        {list.map((r) => {
          const deg = r.targets.filter((t) => t.degraded).length;
          return (
            <div key={r.id} className={`route-item${r.id === selectedId ? ' active' : ''}`} onClick={() => onSelect(r.id)}>
              <div className="ri-line1">
                <span className={`dot ${r.status ? 'dot-online' : 'dot-disabled'}`} />
                <span className="ri-name" style={r.status ? undefined : { color: 'var(--text-muted)' }}>{r.name}</span>
                <span className="ri-actions" onClick={(e) => e.stopPropagation()}>
                  <button
                    type="button" className="icon-btn"
                    aria-label={r.status ? '停用' : '启用'}
                    title={r.status ? '停用（/v1/models 同步移除）' : '启用'}
                    onClick={() => onToggle(r)}
                  >
                    <i className="fa-solid fa-power-off" />
                  </button>
                  <button type="button" className="icon-btn danger" aria-label="删除路由" title="删除路由" onClick={() => onDelete(r)}>
                    <i className="fa-solid fa-trash" />
                  </button>
                </span>
              </div>
              <div className="ri-alias-row"><span className="ri-alias" title={r.alias}>{r.alias}</span></div>
              <div className="ri-line2">
                <span>{r.targets.length}候选</span>
                {deg > 0 && <span className="warn-n">· {deg}降级</span>}
                <span>· 被 {r.refCount ?? 0} 引用</span>
              </div>
            </div>
          );
        })}
        {list.length === 0 && (
          <div style={{ textAlign: 'center', padding: '30px 10px', fontSize: 12, color: 'var(--text-muted)' }}>无匹配路由</div>
        )}
      </div>
    </section>
  );
}

import { Pagination } from 'antd';

/** 标准分页条（列表页通用）：左侧 total 文案 + 右侧 antd Pagination（暗色样式见 tokens.css） */
export default function Pager({ page, size, total, onChange, sizes }: {
  page: number; size: number; total: number;
  onChange: (page: number, size: number) => void;
  sizes?: string[];
}) {
  return (
    <div style={{ padding: '12px 20px', borderTop: '1px solid var(--border)', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 10 }}>
      <span className="mono" style={{ fontSize: 11, color: 'var(--text-muted)' }}>
        共 {total.toLocaleString()} 条
      </span>
      <Pagination
        size="small"
        current={page}
        pageSize={size}
        total={total}
        showSizeChanger
        pageSizeOptions={sizes ?? ['5', '10', '20', '50']}
        showTotal={(t) => `第 ${page} / ${Math.max(1, Math.ceil(t / size))} 页`}
        onChange={(p, s) => onChange(p, s)}
      />
    </div>
  );
}

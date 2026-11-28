/** 统一空态（图标方块 + 标题 + 副文案），对齐 zone 风格 */
export default function EmptyState({ icon = 'fa-inbox', title, hint }: {
  icon?: string; title: string; hint?: string;
}) {
  return (
    <div style={{ padding: '52px 24px', textAlign: 'center' }}>
      <div style={{
        width: 56, height: 56, margin: '0 auto 14px', borderRadius: 16,
        background: 'var(--bg-surface)', display: 'grid', placeItems: 'center',
        color: 'var(--text-muted)', fontSize: 20,
      }}>
        <i className={`fa-solid ${icon}`} />
      </div>
      <div style={{ fontSize: 14, fontWeight: 600, color: 'var(--text-secondary)' }}>{title}</div>
      {hint && <div style={{ fontSize: 12, color: 'var(--text-muted)', marginTop: 4 }}>{hint}</div>}
    </div>
  );
}

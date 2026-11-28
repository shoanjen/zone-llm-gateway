/** 下拉选项等处的「中文 + 英文小注」渲染（与 Field 标签同款视觉） */
export const cnEn = (cn: string, en: string) => (
  <span>
    {cn}
    <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)', marginLeft: 6 }}>{en}</span>
  </span>
);

/** 弹窗/抽屉表单统一字段壳：行首必填 * + 中文标签 + 英文小注（API 字段名）+ 控件下方 hint/错误文案 */
export default function Field({ label, en, required, hint, error, children }: {
  label: React.ReactNode;
  en?: string;
  required?: boolean;
  hint?: React.ReactNode;
  error?: string;
  children: React.ReactNode;
}) {
  return (
    <div style={{ minWidth: 0 }}>
      <label style={{ fontSize: 12, color: 'var(--text-secondary)', display: 'flex', alignItems: 'baseline', gap: 6, marginBottom: 6 }}>
        {required && <span style={{ color: 'var(--danger)' }}>*</span>}
        <span>{label}</span>
        {en && <span className="mono" style={{ fontSize: 10, color: 'var(--text-muted)' }}>{en}</span>}
      </label>
      {children}
      {error ? (
        <div style={{ fontSize: 11, color: 'var(--danger)', marginTop: 4 }}>{error}</div>
      ) : hint ? (
        <div style={{ fontSize: 11, color: 'var(--text-muted)', marginTop: 4 }}>{hint}</div>
      ) : null}
    </div>
  );
}

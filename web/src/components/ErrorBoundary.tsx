import React from 'react';

interface State { error: Error | null; }

/** 全局错误边界：页面崩溃时显示可恢复界面，而非静默卡死。 */
export default class ErrorBoundary extends React.Component<{ children: React.ReactNode }, State> {
  state: State = { error: null };

  static getDerivedStateFromError(error: Error): State {
    return { error };
  }

  componentDidCatch(error: Error, info: React.ErrorInfo) {
    // 错误落 console 便于 dev 排查；生产可接上报
    console.error('[ErrorBoundary]', error, info.componentStack);
  }

  render() {
    if (this.state.error) {
      return (
        <div style={{
          minHeight: '100vh', display: 'grid', placeItems: 'center',
          background: 'var(--bg-deep)', color: 'var(--text-primary)',
        }}>
          <div className="gw-card" style={{ padding: 32, width: 420, textAlign: 'center' }}>
            <i className="fa-solid fa-triangle-exclamation" style={{ fontSize: 28, color: 'var(--danger)' }} />
            <h2 style={{ fontSize: 16, margin: '14px 0 6px' }}>页面发生异常</h2>
            <p className="mono" style={{ fontSize: 11, color: 'var(--text-muted)', wordBreak: 'break-all', lineHeight: '18px' }}>
              {this.state.error.message}
            </p>
            <button
              className="btn-primary"
              onClick={() => { this.setState({ error: null }); window.location.href = '/dashboard'; }}
              style={{
                marginTop: 18, padding: '9px 18px', borderRadius: 8, cursor: 'pointer',
                color: 'var(--primary)', background: 'rgba(79,70,229,.12)',
                border: '1px solid rgba(79,70,229,.3)', fontSize: 13,
              }}
            >
              <i className="fa-solid fa-rotate-right" style={{ marginRight: 6 }} />重载控制台
            </button>
          </div>
        </div>
      );
    }
    return this.props.children;
  }
}

/**
 * 孤儿遮罩清扫器：antd Drawer/Modal 在快速开关或组件卸载时，
 * 偶发残留半透明 mask DOM（.ant-drawer-mask / .ant-modal-wrap），
 * 会以 fixed 全屏层挡住所有点击——表现为「页面点了没反应」。
 * Shell 顶层周期性扫描：遮罩仍在而对应的抽屉/弹窗内容已不在文档中 → 强制移除。
 */
export function startMaskSweeper(intervalMs = 1500): () => void {
  const sweep = () => {
    document.querySelectorAll('.ant-modal-wrap, .ant-drawer').forEach((wrap) => {
      const style = window.getComputedStyle(wrap);
      const hidden = style.display === 'none' || style.visibility === 'hidden';
      if (hidden) return;
      // 容器可见但其内部已无实际内容（被卸载的孤儿）
      const hasContent = wrap.querySelector('.ant-drawer-content, .ant-modal-content');
      if (!hasContent) {
        wrap.remove();
      }
    });
    // 纯 mask 残留（遮罩存在但页面里已无任何抽屉/弹窗内容）
    const anyContent = document.querySelector('.ant-drawer-content, .ant-modal-content');
    if (!anyContent) {
      document.querySelectorAll('.ant-drawer-mask, .ant-modal-mask').forEach((m) => m.remove());
    }
  };
  const timer = window.setInterval(sweep, intervalMs);
  return () => window.clearInterval(timer);
}

import '@testing-library/jest-dom/vitest';
import { afterEach } from 'vitest';
import { cleanup } from '@testing-library/react';

// vitest globals:false 下 RTL 不自动 cleanup，显式挂到全局 afterEach
afterEach(() => {
  cleanup();
  // antd message/modal 为命令式 portal（render 之外挂到 body），RTL cleanup 无法卸载——防跨测试泄漏
  document.querySelectorAll('.ant-message-root, .ant-modal-root').forEach((el) => el.remove());
});

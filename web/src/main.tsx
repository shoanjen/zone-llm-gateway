import React from 'react';
import ReactDOM from 'react-dom/client';
import { ConfigProvider, App as AntApp } from 'antd';
import zhCN from 'antd/locale/zh_CN';
import { BrowserRouter } from 'react-router-dom';
import ErrorBoundary from './components/ErrorBoundary';
import { startMaskSweeper } from './components/MaskSweeper';
import { fetchConsoleConfig } from './api/runtimeConfig';
import { auroraTheme } from './theme';
import App from './App';
import '@fortawesome/fontawesome-free/css/all.min.css';
import './styles/tokens.css';

startMaskSweeper();

// 运行时配置（签名密钥/日志平台地址）先于渲染拉取：失败/超时静默回退构建期缺省，不阻塞渲染
fetchConsoleConfig().finally(() => {
ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <ConfigProvider theme={auroraTheme} locale={zhCN}>
      <AntApp>
        <BrowserRouter>
          <App />
        </BrowserRouter>
      </AntApp>
    </ConfigProvider>
  </React.StrictMode>,
);
});

/// <reference types="vitest" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// 控制台 dev server 缺省 5209（总纲第五节 #34），端口/代理目标可经环境变量覆盖（批 1 解耦）；
// VITE_PORT / VITE_PREVIEW_PORT / VITE_PROXY_TARGET
export default defineConfig({
  plugins: [react()],
  server: {
    port: Number(process.env.VITE_PORT) || 5209,
    strictPort: true,
    proxy: {
      '/api': {
        target: process.env.VITE_PROXY_TARGET || 'http://localhost:8215',
        changeOrigin: true,
      },
    },
  },
  preview: {
    port: Number(process.env.VITE_PREVIEW_PORT) || 5210,
    strictPort: true,
    proxy: {
      '/api': {
        target: process.env.VITE_PROXY_TARGET || 'http://localhost:8215',
        changeOrigin: true,
      },
    },
  },
  // TDD 测试基线（specs/002-route-canvas-editor：vitest + testing-library，jsdom 环境）
  test: {
    environment: 'jsdom',
    globals: false,
    setupFiles: './src/test/setup.ts',
    include: ['src/**/*.test.{ts,tsx}'],
  },
});

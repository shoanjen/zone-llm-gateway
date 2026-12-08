/// <reference types="vitest" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// 控制台 dev server 固定 5209（总纲第五节 #34），proxy 管理面到网关 8215
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5209,
    strictPort: true,
    proxy: {
      '/api': {
        target: 'http://localhost:8215',
        changeOrigin: true,
      },
    },
  },
  preview: {
    port: 5210,
    strictPort: true,
    proxy: {
      '/api': {
        target: 'http://localhost:8215',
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

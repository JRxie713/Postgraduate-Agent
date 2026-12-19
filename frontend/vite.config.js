import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// https://vite.dev/config/
const proxy = {
  '/api': {
    target: 'http://127.0.0.1:8080',
    changeOrigin: true,
    xfwd: true
  },
  '/ws': {
    target: 'ws://127.0.0.1:8080',
    ws: true,
    changeOrigin: true
  },
  '/mock-uploads': {
    target: 'http://127.0.0.1:8080',
    changeOrigin: true
  }
}

export default defineConfig({
  plugins: [vue()],
  build: {
    rollupOptions: {
      output: {
        // 只固定 Vue 运行时；ECharts 按 EChart.vue 的实际引用进行 tree-shaking。
        manualChunks: { vue: ['vue'] }
      }
    }
  },
  server: {
    // 本地联调用普通 HTTP：localhost:5173，无需 HTTPS 证书与 hosts 映射
    host: 'localhost',
    port: 5173,
    strictPort: true,
    proxy
  },
  // 性能测试必须针对生产预览，且保持与开发环境一致的接口代理。
  preview: {
    host: '127.0.0.1',
    port: 4173,
    strictPort: true,
    proxy
  }
})

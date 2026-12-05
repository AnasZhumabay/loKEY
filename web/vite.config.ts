import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// В разработке /v1 проксируется на локальный бэкенд (docker compose в ../backend).
// В проде сайт и API на одном домене: Caddy отдаёт сайт, а /v1/* и /health/* — в api.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/v1': { target: process.env.LOKEY_API ?? 'http://127.0.0.1:8080', changeOrigin: true },
      '/health': { target: process.env.LOKEY_API ?? 'http://127.0.0.1:8080', changeOrigin: true },
    },
  },
  build: { target: 'es2022', sourcemap: false },
})
